package cn.iocoder.yudao.module.rental.service;

import cn.iocoder.yudao.module.ai.dal.dataobject.model.AiModelDO;
import cn.iocoder.yudao.module.ai.service.model.AiModelService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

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
