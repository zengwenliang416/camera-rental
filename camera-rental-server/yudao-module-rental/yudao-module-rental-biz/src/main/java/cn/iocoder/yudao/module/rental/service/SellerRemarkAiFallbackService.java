package cn.iocoder.yudao.module.rental.service;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.ai.dal.dataobject.model.AiModelDO;
import cn.iocoder.yudao.module.ai.enums.model.AiModelTypeEnum;
import cn.iocoder.yudao.module.ai.enums.model.AiPlatformEnum;
import cn.iocoder.yudao.module.ai.service.model.AiModelService;
import cn.iocoder.yudao.module.ai.util.AiUtils;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientResponseException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Service
@Slf4j
public class SellerRemarkAiFallbackService {

    static final BigDecimal MIN_CONFIDENCE = new BigDecimal("0.9800");
    private static final Set<String> ANSWER_MODES = Set.of("EXPLICIT_PERIOD", "LOGISTICS_DERIVED", "INSUFFICIENT");
    private static final int MAX_REMARK_LENGTH = 2_000;
    private static final Duration OUTAGE_PAUSE = Duration.ofMinutes(5);
    private static final Instant NOT_PAUSED = Instant.MIN;
    private static final String SYSTEM_PROMPT = """
            You extract rental dates from a Chinese seller remark. Never guess missing dates.
            Return one JSON object only, without Markdown:
            {"sourceMode":"EXPLICIT_PERIOD|LOGISTICS_DERIVED|INSUFFICIENT",
             "shipDate":"yyyy-MM-dd|null","receiveDate":"yyyy-MM-dd|null",
             "returnDate":"yyyy-MM-dd|null","billableStartDate":"yyyy-MM-dd|null",
             "billableEndDate":"yyyy-MM-dd|null","confidence":0.0,
             "ambiguous":true,"evidenceFields":["shipDate","receiveDate","returnDate"]}
            Rules: an explicit rental period overrides derived billing dates. Otherwise billing starts
            the day after receipt and includes the return day. A repeated later shipping date may mean
            customer return only when context makes that explicit. Missing years must be inferred from
            the supplied order date within six months. Use INSUFFICIENT when any required fact conflicts
            or is not supported. Do not include customer text, names, phones, addresses or explanations.
            """;

    private final AiModelService aiModelService;
    private final SellerRemarkChatModels chatModels;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private volatile Instant pausedUntil = NOT_PAUSED;

    public SellerRemarkAiFallbackService(AiModelService aiModelService, SellerRemarkChatModels chatModels,
                                         ObjectMapper objectMapper, @Qualifier("xianyuClock") Clock clock) {
        this.aiModelService = aiModelService;
        this.chatModels = chatModels;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public boolean isPaused() {
        return clock.instant().isBefore(pausedUntil);
    }

    public void resume() {
        pausedUntil = NOT_PAUSED;
    }

    public Optional<AiModelDO> defaultChatModel() {
        try {
            return Optional.of(aiModelService.getRequiredDefaultModel(AiModelTypeEnum.CHAT.getType()));
        } catch (ServiceException ex) {
            log.warn("[seller-remark-ai] no default chat model code={}", ex.getCode());
            return Optional.empty();
        }
    }

    public SellerRemarkAiAnswer ask(String sellerRemark, LocalDate referenceDate, AiModelDO model) {
        try {
            ChatModel chatModel = chatModels.forModel(model);
            AiPlatformEnum platform = AiPlatformEnum.validatePlatform(model.getPlatform());
            ChatOptions options = AiUtils.buildChatOptions(
                    platform, model.getModel(), model.getTemperature(), model.getMaxTokens());
            String input = objectMapper.writeValueAsString(new Request(
                    referenceDate, abbreviate(sellerRemark)));
            ChatResponse response = callPausingOnOutage(chatModel, new Prompt(List.of(
                    new SystemMessage(SYSTEM_PROMPT),
                    new UserMessage(input)), options));
            String content = AiUtils.getChatResponseContent(response);
            if (content == null || content.isBlank()) {
                log.warn("[seller-remark-ai] call failed code=EMPTY_RESPONSE");
                return SellerRemarkAiAnswer.failed();
            }
            return validateDecision(content, referenceDate, model);
        } catch (Exception ex) {
            log.warn("[seller-remark-ai] call failed code={}", ex.getClass().getSimpleName());
            return SellerRemarkAiAnswer.failed();
        }
    }

    private ChatResponse callPausingOnOutage(ChatModel chatModel, Prompt prompt) {
        ChatResponse response;
        try {
            response = chatModel.call(prompt);
        } catch (RuntimeException ex) {
            pausedUntil = isPlatformOutage(ex) ? clock.instant().plus(OUTAGE_PAUSE) : NOT_PAUSED;
            throw ex;
        }
        pausedUntil = NOT_PAUSED;
        return response;
    }

    private static boolean isPlatformOutage(RuntimeException ex) {
        if (ex instanceof RestClientResponseException responseException) {
            HttpStatusCode status = responseException.getStatusCode();
            return status.is5xxServerError() || status.isSameCodeAs(HttpStatus.TOO_MANY_REQUESTS);
        }
        return !(ex instanceof NonTransientAiException);
    }

    SellerRemarkAiAnswer validateDecision(String rawContent, LocalDate referenceDate, AiModelDO model) {
        JsonNode root;
        try {
            root = objectMapper.readTree(stripCodeFence(rawContent));
        } catch (JsonProcessingException ex) {
            return SellerRemarkAiAnswer.failed();
        }
        String sourceMode = root.isObject() ? text(root, "sourceMode") : null;
        if (sourceMode == null || !ANSWER_MODES.contains(sourceMode)) {
            return SellerRemarkAiAnswer.failed();
        }
        if ("INSUFFICIENT".equals(sourceMode) || root.path("ambiguous").asBoolean(true)) {
            return SellerRemarkAiAnswer.rejected();
        }
        JsonNode confidenceNode = root.path("confidence");
        if (confidenceNode.isNumber() && !isProbability(confidenceNode)) {
            return SellerRemarkAiAnswer.failed();
        }
        BigDecimal confidence = confidenceNode.decimalValue().setScale(4, RoundingMode.HALF_UP);
        if (confidence.compareTo(MIN_CONFIDENCE) < 0) {
            return SellerRemarkAiAnswer.rejected();
        }
        LocalDate shipDate = date(root, "shipDate");
        LocalDate receiveDate = date(root, "receiveDate");
        LocalDate returnDate = date(root, "returnDate");
        LocalDate billableStartDate = date(root, "billableStartDate");
        LocalDate billableEndDate = date(root, "billableEndDate");
        if (!hasRequiredEvidence(root) || !validLogistics(referenceDate, shipDate, receiveDate, returnDate)) {
            return SellerRemarkAiAnswer.rejected();
        }
        if ("LOGISTICS_DERIVED".equals(sourceMode)) {
            billableStartDate = receiveDate.plusDays(1);
            billableEndDate = returnDate;
        }
        if (!validBillable(receiveDate, returnDate, billableStartDate, billableEndDate)) {
            return SellerRemarkAiAnswer.rejected();
        }
        SellerRemarkRentalPeriod period = SellerRemarkRentalPeriod.success(
                SellerRemarkRentalPeriodResolver.VERSION, billableStartDate, billableEndDate,
                shipDate, receiveDate, returnDate);
        return SellerRemarkAiAnswer.accepted(new SellerRemarkResolution(
                period, "AI", confidence, model.getModel(), root.path("evidenceFields").toString()));
    }

    private static boolean isProbability(JsonNode number) {
        return Double.isFinite(number.doubleValue())
                && number.decimalValue().signum() >= 0
                && number.decimalValue().compareTo(BigDecimal.ONE) <= 0;
    }

    private static boolean validLogistics(LocalDate referenceDate, LocalDate shipDate,
                                          LocalDate receiveDate, LocalDate returnDate) {
        return shipDate != null && receiveDate != null && returnDate != null
                && !shipDate.isBefore(referenceDate)
                && !receiveDate.isBefore(shipDate)
                && !returnDate.isBefore(receiveDate)
                && !returnDate.isAfter(referenceDate.plusYears(1));
    }

    private static boolean validBillable(LocalDate receiveDate, LocalDate returnDate,
                                         LocalDate startDate, LocalDate endDate) {
        return startDate != null && endDate != null
                && !startDate.isBefore(receiveDate)
                && !endDate.isBefore(startDate)
                && !endDate.isAfter(returnDate);
    }

    private static boolean hasRequiredEvidence(JsonNode root) {
        JsonNode fields = root.path("evidenceFields");
        return fields.isArray()
                && contains(fields, "shipDate")
                && contains(fields, "receiveDate")
                && contains(fields, "returnDate");
    }

    private static boolean contains(JsonNode array, String value) {
        for (JsonNode element : array) {
            if (value.equals(element.asText())) {
                return true;
            }
        }
        return false;
    }

    private static LocalDate date(JsonNode root, String field) {
        String value = text(root, field);
        if (value == null || "null".equalsIgnoreCase(value)) {
            return null;
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeException ex) {
            return null;
        }
    }

    private static String text(JsonNode root, String field) {
        JsonNode value = root.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static String stripCodeFence(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        if (!trimmed.startsWith("```")) {
            return trimmed;
        }
        int firstLineEnd = trimmed.indexOf('\n');
        int lastFence = trimmed.lastIndexOf("```");
        return firstLineEnd < 0 || lastFence <= firstLineEnd
                ? trimmed : trimmed.substring(firstLineEnd + 1, lastFence).trim();
    }

    private static String abbreviate(String value) {
        return value.length() <= MAX_REMARK_LENGTH ? value : value.substring(0, MAX_REMARK_LENGTH);
    }

    private record Request(LocalDate orderDate, String sellerRemark) {
    }

}
