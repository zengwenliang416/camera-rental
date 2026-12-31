package cn.iocoder.yudao.module.rental.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import cn.iocoder.yudao.module.ai.dal.dataobject.model.AiModelDO;
import cn.iocoder.yudao.module.ai.enums.model.AiPlatformEnum;
import cn.iocoder.yudao.module.ai.service.model.AiModelService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SellerRemarkAiFallbackServiceTest {

    private final SellerRemarkAiFallbackService service = new SellerRemarkAiFallbackService(
            mock(AiModelService.class), mock(SellerRemarkChatModels.class), new ObjectMapper(), Clock.systemUTC());
    private final AiModelDO model = AiModelDO.builder().model("gpt-5.6-luna").build();

    @Test
    void acceptsHighConfidenceStructuredLogisticsDecision() {
        String json = """
                {"sourceMode":"LOGISTICS_DERIVED","shipDate":"2026-08-03",
                 "receiveDate":"2026-08-04","returnDate":"2026-08-08",
                 "billableStartDate":null,"billableEndDate":null,"confidence":0.995,
                 "ambiguous":false,
                 "evidenceFields":["shipDate","receiveDate","returnDate"]}""";

        SellerRemarkAiAnswer answer = service.validateDecision(json, LocalDate.of(2026, 8, 2), model);

        assertEquals(SellerRemarkAiAnswer.Outcome.ACCEPTED, answer.outcome());
        SellerRemarkResolution result = answer.resolution();
        assertEquals("AI", result.source());
        assertEquals(LocalDate.of(2026, 8, 5), result.period().billableStartDate());
        assertEquals(LocalDate.of(2026, 8, 8), result.period().billableEndDate());
        assertEquals("gpt-5.6-luna", result.model());
        assertEquals("[\"shipDate\",\"receiveDate\",\"returnDate\"]", result.evidenceJson());
    }

    @Test
    void rejectsLowConfidenceOrAmbiguousDecision() {
        String json = """
                {"sourceMode":"LOGISTICS_DERIVED","shipDate":"2026-08-03",
                 "receiveDate":"2026-08-04","returnDate":"2026-08-08",
                 "confidence":0.90,"ambiguous":false,
                 "evidenceFields":["shipDate","receiveDate","returnDate"]}""";

        SellerRemarkAiAnswer answer = service.validateDecision(json, LocalDate.of(2026, 8, 2), model);

        assertEquals(SellerRemarkAiAnswer.Outcome.REJECTED, answer.outcome());
    }

    @Test
    void rejectsDatesBeforeOrderOrUnsupportedEvidence() {
        String json = """
                {"sourceMode":"EXPLICIT_PERIOD","shipDate":"2026-08-01",
                 "receiveDate":"2026-08-04","returnDate":"2026-08-08",
                 "billableStartDate":"2026-08-05","billableEndDate":"2026-08-08",
                 "confidence":0.999,"ambiguous":false,
                 "evidenceFields":["receiveDate","returnDate"]}""";

        SellerRemarkAiAnswer answer = service.validateDecision(json, LocalDate.of(2026, 8, 2), model);

        assertEquals(SellerRemarkAiAnswer.Outcome.REJECTED, answer.outcome());
    }

    @Test
    void answerWithoutChoicesIsAFailedCallLoggedWithoutTheRemark() {
        String remark = "假名测试丁号 19900007890 收货后再说";
        AiModelDO openAiModel = AiModelDO.builder().id(1L).keyId(2L).model("fake-chat-model")
                .platform(AiPlatformEnum.OPENAI.getPlatform()).temperature(0.0).maxTokens(512).build();
        SellerRemarkChatModels chatModels = mock(SellerRemarkChatModels.class);
        ChatModel chatModel = mock(ChatModel.class);
        when(chatModels.forModel(openAiModel)).thenReturn(chatModel);
        when(chatModel.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of()));
        SellerRemarkAiFallbackService service = new SellerRemarkAiFallbackService(mock(AiModelService.class),
                chatModels, new ObjectMapper().registerModule(new JavaTimeModule()), Clock.systemUTC());
        Logger logger = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        ListAppender<ILoggingEvent> logged = new ListAppender<>();
        logged.start();
        logger.addAppender(logged);
        try {
            SellerRemarkAiAnswer answer = service.ask(remark, LocalDate.of(2026, 8, 2), openAiModel);

            assertEquals(SellerRemarkAiAnswer.Outcome.FAILED, answer.outcome());
        } finally {
            logger.detachAppender(logged);
        }
        String log = logged.list.stream().map(ILoggingEvent::getFormattedMessage).collect(Collectors.joining("\n"));
        assertThat(log).contains("[seller-remark-ai] call failed code=EMPTY_RESPONSE")
                .doesNotContain("19900007890", "假名测试丁号");
    }

    @Test
    void treatsContentThatIsNotAnAnswerAsAFailedCall() {
        LocalDate orderDate = LocalDate.of(2026, 8, 2);

        assertEquals(SellerRemarkAiAnswer.Outcome.FAILED,
                service.validateDecision("rate limited, try later", orderDate, model).outcome());
        assertEquals(SellerRemarkAiAnswer.Outcome.FAILED,
                service.validateDecision(null, orderDate, model).outcome());
        assertEquals(SellerRemarkAiAnswer.Outcome.FAILED,
                service.validateDecision("{\"error\":\"overloaded\"}", orderDate, model).outcome());
    }

}
