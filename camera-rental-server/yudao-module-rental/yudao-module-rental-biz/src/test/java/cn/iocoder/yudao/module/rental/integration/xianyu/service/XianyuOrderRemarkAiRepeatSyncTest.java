package cn.iocoder.yudao.module.rental.integration.xianyu.service;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.bean.copier.CopyOptions;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.ai.dal.dataobject.model.AiModelDO;
import cn.iocoder.yudao.module.ai.service.model.AiModelService;
import cn.iocoder.yudao.module.rental.dal.dataobject.xianyu.XianyuOrderDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.xianyu.XianyuOrderRemarkAiAttemptDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.xianyu.XianyuRawPayloadDO;
import cn.iocoder.yudao.module.rental.dal.mysql.xianyu.XianyuOrderMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.xianyu.XianyuOrderRemarkAiAttemptMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.xianyu.XianyuOrderRemarkHistoryMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.xianyu.XianyuRawPayloadMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.xianyu.XianyuSyncCursorMapper;
import cn.iocoder.yudao.module.rental.service.SellerRemarkAiFallbackService;
import cn.iocoder.yudao.module.rental.service.SellerRemarkRentalPeriodParser;
import cn.iocoder.yudao.module.rental.service.SellerRemarkRentalPeriodResolver;
import cn.iocoder.yudao.module.rental.service.logistics.XianyuOrderDeliverySyncService;
import cn.iocoder.yudao.module.rental.service.reconciliation.RentalChannelOrderReconciliationResult;
import cn.iocoder.yudao.module.rental.service.reconciliation.RentalChannelOrderReconciliationService;
import cn.iocoder.yudao.module.rental.service.reconciliation.RentalRemarkPlanChangeClassifier;
import cn.iocoder.yudao.module.rental.service.reconciliation.RentalRemarkPlanUpdate;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpServerErrorException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class XianyuOrderRemarkAiRepeatSyncTest {

    private static final long SHOP_ID = 7L;
    private static final long ORDER_TIME = 1797732000L;
    private static final String UNREADABLE_REMARK = "客户说下周再来取机，日期还没定";
    private static final String INSUFFICIENT = """
            {"sourceMode":"INSUFFICIENT","shipDate":null,"receiveDate":null,"returnDate":null,
             "billableStartDate":null,"billableEndDate":null,"confidence":0.2,"ambiguous":true,
             "evidenceFields":[]}""";
    private static final String ACCEPTED = """
            {"sourceMode":"LOGISTICS_DERIVED","shipDate":"2026-12-21","receiveDate":"2026-12-22",
             "returnDate":"2026-12-25","billableStartDate":null,"billableEndDate":null,
             "confidence":0.995,"ambiguous":false,
             "evidenceFields":["shipDate","receiveDate","returnDate"]}""";

    private final Map<Long, XianyuOrderDO> orderRows = new LinkedHashMap<>();
    private final Map<Long, XianyuOrderRemarkAiAttemptDO> attemptRows = new LinkedHashMap<>();
    private final CountingChatModel chatModel = new CountingChatModel();
    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-25T12:00:00Z"));
    private AiModelDO model = chatModel("fake-chat-model");
    private XianyuOrderMapper orderMapper;
    private XianyuOrderRemarkAiAttemptMapper attemptMapper;
    private XianyuRawPayloadMapper rawPayloadMapper;
    private RentalChannelOrderReconciliationService reconciliationService;
    private AiModelService aiModelService;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(9L);
        orderMapper = statefulOrderMapper();
        attemptMapper = statefulAttemptMapper();
        rawPayloadMapper = mock(XianyuRawPayloadMapper.class);
        when(rawPayloadMapper.selectByTenantIdAndSourceAndHashForUpdate(eq(9L), any(), any(), any()))
                .thenReturn(XianyuRawPayloadDO.builder().id(99L).build());
        reconciliationService = mock(RentalChannelOrderReconciliationService.class);
        RentalChannelOrderReconciliationResult converted = new RentalChannelOrderReconciliationResult(
                "CONVERTED", 1L, null, null, "READY", true);
        when(reconciliationService.reconcile(anyLong(), any(RentalRemarkPlanUpdate.class))).thenReturn(converted);
        when(reconciliationService.reconcile(any())).thenReturn(converted);
        when(reconciliationService.isConfigurationSkipped(any(), any(), anyBoolean())).thenReturn(false);
        aiModelService = mock(AiModelService.class);
        when(aiModelService.getRequiredDefaultModel(any())).thenAnswer(invocation -> model);
        when(aiModelService.getChatModel(anyLong())).thenReturn(chatModel);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    void unchangedRemarkThatAiCannotReadIsAskedOnceAcrossRepeatedSyncs() {
        chatModel.answer(() -> INSUFFICIENT);
        XianyuOrderPersistenceService service = newService();

        for (int sync = 0; sync < 5; sync++) {
            service.persistOrderDetail(SHOP_ID, detail("FAKE-1", UNREADABLE_REMARK));
        }

        assertEquals(1, chatModel.calls());
        assertEquals("PENDING", onlyOrder().getRemarkParseStatus());
        assertEquals("RULE", onlyOrder().getRemarkParseSource());
        assertEquals("REJECTED", onlyAttempt().getOutcome());
    }

    @Test
    void remarkAiReadsOnFirstSyncIsWrittenOnceAndNotAskedAgain() {
        chatModel.answer(() -> ACCEPTED);
        XianyuOrderPersistenceService service = newService();

        for (int sync = 0; sync < 4; sync++) {
            service.persistOrderDetail(SHOP_ID, detail("FAKE-2", "下周一顺丰发出，周二到，周五寄回"));
        }

        assertEquals(1, chatModel.calls());
        XianyuOrderDO order = onlyOrder();
        assertEquals("SUCCESS", order.getRemarkParseStatus());
        assertEquals("AI", order.getRemarkParseSource());
        assertEquals("fake-chat-model", order.getRemarkParseModel());
        assertEquals(LocalDate.of(2026, 12, 23), order.getBillableStartDate());
        assertEquals(LocalDate.of(2026, 12, 25), order.getBillableEndDate());
        assertEquals(LocalDate.of(2026, 12, 21), order.getShipDate());
        assertEquals(LocalDate.of(2026, 12, 25), order.getReturnDate());
    }

    @Test
    void answeredRemarkIsNotAskedAgainAfterRestart() {
        chatModel.answer(() -> INSUFFICIENT);
        newService().persistOrderDetail(SHOP_ID, detail("FAKE-3", UNREADABLE_REMARK));

        newService().persistOrderDetail(SHOP_ID, detail("FAKE-3", UNREADABLE_REMARK));

        assertEquals(1, chatModel.calls());
    }

    @Test
    void changingAnyPartOfTheQuestionAsksExactlyOnceMore() {
        chatModel.answer(() -> INSUFFICIENT);
        XianyuOrderPersistenceService service = newService();
        String edited = UNREADABLE_REMARK + "。";

        service.persistOrderDetail(SHOP_ID, detail("FAKE-4", UNREADABLE_REMARK));
        service.persistOrderDetail(SHOP_ID, detail("FAKE-4", edited));
        service.persistOrderDetail(SHOP_ID, detail("FAKE-4", edited, ORDER_TIME + 86_400));
        model = chatModel("fake-chat-model-2");
        service.persistOrderDetail(SHOP_ID, detail("FAKE-4", edited, ORDER_TIME + 86_400));
        onlyAttempt().setParseVersion("SELLER_REMARK_V6_AI");
        service.persistOrderDetail(SHOP_ID, detail("FAKE-4", edited, ORDER_TIME + 86_400));
        assertEquals(5, chatModel.calls());

        service.persistOrderDetail(SHOP_ID, detail("FAKE-4", edited, ORDER_TIME + 86_400));
        assertEquals(5, chatModel.calls());

        service.persistOrderDetail(SHOP_ID, detail("FAKE-4", UNREADABLE_REMARK, ORDER_TIME + 86_400));
        service.persistOrderDetail(SHOP_ID, detail("FAKE-4", UNREADABLE_REMARK, ORDER_TIME + 86_400));
        assertEquals(6, chatModel.calls());
    }

    @Test
    void failedCallsAreRetriedAfterGrowingDelaysAndRecoverOnceTheKeyWorks() {
        chatModel.fail(() -> new IllegalStateException("401 - invalid api key"));
        XianyuOrderPersistenceService service = newService();
        service.persistOrderDetail(SHOP_ID, detail("FAKE-5", UNREADABLE_REMARK));
        assertEquals(1, chatModel.calls());
        assertEquals("FAILED", onlyAttempt().getOutcome());

        for (long delayMinutes : new long[]{10, 20, 40, 80, 160, 320, 640, 1280, 1440, 1440}) {
            int callsBefore = chatModel.calls();
            clock.advance(Duration.ofMinutes(delayMinutes).minusSeconds(1));
            service.persistOrderDetail(SHOP_ID, detail("FAKE-5", UNREADABLE_REMARK));
            assertEquals(callsBefore, chatModel.calls(), "retried before " + delayMinutes + " minutes");
            clock.advance(Duration.ofSeconds(1));
            service.persistOrderDetail(SHOP_ID, detail("FAKE-5", UNREADABLE_REMARK));
            assertEquals(callsBefore + 1, chatModel.calls(), "not retried after " + delayMinutes + " minutes");
            assertEquals("PENDING", onlyOrder().getRemarkParseStatus());
        }

        chatModel.answer(() -> ACCEPTED);
        clock.advance(Duration.ofHours(24));
        service.persistOrderDetail(SHOP_ID, detail("FAKE-5", UNREADABLE_REMARK));
        service.persistOrderDetail(SHOP_ID, detail("FAKE-5", UNREADABLE_REMARK));

        assertEquals(12, chatModel.calls());
        assertEquals("SUCCESS", onlyOrder().getRemarkParseStatus());
        assertEquals(LocalDate.of(2026, 12, 23), onlyOrder().getBillableStartDate());
        assertEquals("ACCEPTED", onlyAttempt().getOutcome());
        assertEquals(0, onlyAttempt().getConsecutiveFailures());
    }

    @Test
    void retryDelayStartsWhenTheFailedCallReturnsNotWhenItWasSent() {
        chatModel.fail(() -> new IllegalStateException("500 - upstream error"));
        chatModel.whileCalling(() -> clock.advance(Duration.ofMinutes(19)));
        XianyuOrderPersistenceService service = newService();
        service.persistOrderDetail(SHOP_ID, detail("FAKE-10", UNREADABLE_REMARK));
        chatModel.whileCalling(() -> { });

        clock.advance(Duration.ofMinutes(10).minusSeconds(1));
        service.persistOrderDetail(SHOP_ID, detail("FAKE-10", UNREADABLE_REMARK));
        assertEquals(1, chatModel.calls());

        clock.advance(Duration.ofSeconds(1));
        service.persistOrderDetail(SHOP_ID, detail("FAKE-10", UNREADABLE_REMARK));
        assertEquals(2, chatModel.calls());
    }

    @Test
    void unparseableAiContentIsRetriedLikeAFailedCall() {
        chatModel.answer(() -> "sorry, I cannot produce JSON right now");
        XianyuOrderPersistenceService service = newService();
        service.persistOrderDetail(SHOP_ID, detail("FAKE-6", UNREADABLE_REMARK));

        clock.advance(Duration.ofMinutes(10));
        service.persistOrderDetail(SHOP_ID, detail("FAKE-6", UNREADABLE_REMARK));

        assertEquals(2, chatModel.calls());
        assertEquals("FAILED", onlyAttempt().getOutcome());
        assertEquals(2, onlyAttempt().getConsecutiveFailures());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1e400", "95"})
    void confidenceOutsideZeroToOneIsRetriedLikeAFailedCallWithoutFailingTheSave(String confidence) {
        chatModel.answer(() -> ACCEPTED.replace("0.995", confidence));
        XianyuOrderPersistenceService service = newService();

        service.persistOrderDetail(SHOP_ID, detail("FAKE-9", UNREADABLE_REMARK));
        clock.advance(Duration.ofMinutes(10).minusSeconds(1));
        service.persistOrderDetail(SHOP_ID, detail("FAKE-9", UNREADABLE_REMARK));

        assertEquals(1, chatModel.calls());
        assertEquals("PENDING", onlyOrder().getRemarkParseStatus());
        assertEquals("RULE", onlyOrder().getRemarkParseSource());
        assertEquals("FAILED", onlyAttempt().getOutcome());
        assertEquals(1, onlyAttempt().getConsecutiveFailures());
    }

    @Test
    void manualReparseAsksEveryTimeAndSyncKeepsRespectingTheRetryDelay() {
        chatModel.answer(() -> INSUFFICIENT);
        XianyuOrderPersistenceService service = newService();
        service.persistOrderDetail(SHOP_ID, detail("FAKE-7", UNREADABLE_REMARK));

        service.reparseRentalPeriods(100);
        assertEquals(2, chatModel.calls());

        chatModel.fail(() -> new IllegalStateException("503 - service unavailable"));
        clock.advance(Duration.ofMinutes(1));
        service.reparseRentalPeriods(100);
        clock.advance(Duration.ofMinutes(1));
        service.reparseRentalPeriods(100);
        assertEquals(4, chatModel.calls());
        assertEquals(2, onlyAttempt().getConsecutiveFailures());
        assertEquals(LocalDateTime.of(2026, 12, 25, 20, 2), onlyAttempt().getAttemptedAt());

        service.persistOrderDetail(SHOP_ID, detail("FAKE-7", UNREADABLE_REMARK));
        assertEquals(4, chatModel.calls());
    }

    @Test
    void backfillDoesNotAskAgainForAnAnsweredRemark() {
        chatModel.answer(() -> INSUFFICIENT);
        XianyuOrderPersistenceService service = newService();
        service.persistOrderDetail(SHOP_ID, detail("FAKE-8", UNREADABLE_REMARK));
        onlyOrder().setRemarkParseVersion("SELLER_REMARK_V6");

        assertEquals(1, service.backfillMissingRentalPeriods(100));

        assertEquals(1, chatModel.calls());
        assertEquals(SellerRemarkRentalPeriodResolver.VERSION, onlyOrder().getRemarkParseVersion());
    }

    @Test
    void platformOutageIsAskedOnceInASyncRoundAndEveryOrderIsStillSaved() {
        chatModel.fail(() -> new HttpServerErrorException(HttpStatus.BAD_GATEWAY));
        XianyuOrderPersistenceService service = newService();

        service.persistOrderDetail(SHOP_ID, detail("FAKE-11", UNREADABLE_REMARK));
        service.persistOrderDetail(SHOP_ID, detail("FAKE-12", UNREADABLE_REMARK));
        service.persistOrderDetail(SHOP_ID, detail("FAKE-13", UNREADABLE_REMARK));

        assertEquals(1, chatModel.calls());
        assertEquals(List.of("FAKE-11", "FAKE-12", "FAKE-13"),
                orderRows.values().stream().map(XianyuOrderDO::getExternalOrderId).toList());
        orderRows.values().forEach(order -> assertEquals("PENDING", order.getRemarkParseStatus()));
        assertEquals(Set.of(orderId("FAKE-11")), attemptRows.keySet());
    }

    @Test
    void remarksTheRuleReadsOrWithNothingToAskNeverReachTheAi() {
        XianyuOrderPersistenceService service = newService();

        service.persistOrderDetail(SHOP_ID, detail("FAKE-R", "发货12.21 收货12.22 发回12.25"));
        service.persistOrderDetail(SHOP_ID, detail("FAKE-E", ""));
        service.persistOrderDetail(SHOP_ID, """
                {"code":0,"data":{"order_no":"FAKE-N","order_status":22,"pay_amount":12800,
                "seller_remark":"%s","update_time":1797735600,
                "goods":{"product_id":"fake-product","item_id":"fake-item"}}}""".formatted(UNREADABLE_REMARK));

        assertEquals(0, chatModel.calls());
        assertTrue(attemptRows.isEmpty());
    }

    private XianyuOrderPersistenceService newService() {
        SellerRemarkRentalPeriodResolver resolver = new SellerRemarkRentalPeriodResolver(
                new SellerRemarkRentalPeriodParser(),
                new SellerRemarkAiFallbackService(aiModelService,
                        new ObjectMapper().registerModule(new JavaTimeModule())));
        return new XianyuOrderPersistenceServiceImpl(
                new XianyuOrderPayloadParser(new ObjectMapper(), new XianyuChannelIdentifierNormalizer()),
                new XianyuPayloadHasher(),
                rawPayloadMapper,
                orderMapper,
                mock(XianyuSyncCursorMapper.class),
                new XianyuSyncCursorAdvancer(),
                reconciliationService,
                mock(XianyuOrderDeliverySyncService.class),
                resolver,
                new XianyuOrderRemarkHistoryService(mock(XianyuOrderRemarkHistoryMapper.class)),
                new XianyuOrderRemarkAiAttemptService(attemptMapper),
                new RentalRemarkPlanChangeClassifier(),
                clock);
    }

    private static AiModelDO chatModel(String name) {
        return AiModelDO.builder().id(1L).model(name).platform("OpenAI").temperature(0.0).maxTokens(512).build();
    }

    private static String detail(String orderNo, String remark) {
        return detail(orderNo, remark, ORDER_TIME);
    }

    private static String detail(String orderNo, String remark, long orderTime) {
        return """
                {"code":0,"data":{"order_no":"%s","order_status":22,"pay_amount":12800,
                "seller_remark":"%s","order_time":%d,"create_time":%d,
                "update_time":1797735600,"goods":{"product_id":"fake-product","item_id":"fake-item"}}}"""
                .formatted(orderNo, remark, orderTime, orderTime);
    }

    private Long orderId(String externalOrderId) {
        return orderRows.values().stream()
                .filter(row -> row.getExternalOrderId().equals(externalOrderId))
                .findFirst().orElseThrow().getId();
    }

    private XianyuOrderDO onlyOrder() {
        assertEquals(1, orderRows.size());
        return orderRows.values().iterator().next();
    }

    private XianyuOrderRemarkAiAttemptDO onlyAttempt() {
        assertEquals(1, attemptRows.size());
        return attemptRows.values().iterator().next();
    }

    private XianyuOrderMapper statefulOrderMapper() {
        XianyuOrderMapper mapper = mock(XianyuOrderMapper.class);
        when(mapper.selectByShopIdAndExternalOrderIdForUpdate(anyLong(), anyString())).thenAnswer(invocation ->
                orderRows.values().stream()
                        .filter(row -> row.getShopId().equals(invocation.getArgument(0))
                                && row.getExternalOrderId().equals(invocation.getArgument(1)))
                        .findFirst().map(XianyuOrderRemarkAiRepeatSyncTest::copy).orElse(null));
        when(mapper.insert(any(XianyuOrderDO.class))).thenAnswer(invocation -> {
            XianyuOrderDO row = invocation.getArgument(0);
            row.setId(1000L + orderRows.size());
            orderRows.put(row.getId(), copy(row));
            return 1;
        });
        when(mapper.updateById(any(XianyuOrderDO.class))).thenAnswer(invocation -> {
            XianyuOrderDO change = invocation.getArgument(0);
            BeanUtil.copyProperties(change, orderRows.get(change.getId()), CopyOptions.create().ignoreNullValue());
            return 1;
        });
        when(mapper.selectById(any())).thenAnswer(invocation -> copy(orderRows.get(invocation.getArgument(0))));
        when(mapper.selectByIdForUpdate(any())).thenAnswer(invocation ->
                copy(orderRows.get(invocation.getArgument(0))));
        when(mapper.selectMissingRentalPeriodRefs(anyString(), anyInt())).thenAnswer(invocation ->
                orderRows.values().stream()
                        .filter(row -> row.getRentalPeriodStatus() == null
                                || !invocation.getArgument(0).equals(row.getRemarkParseVersion()))
                        .map(XianyuOrderRemarkAiRepeatSyncTest::copy).toList());
        when(mapper.selectRemarkReparseCandidates(any(), anyInt())).thenAnswer(invocation -> {
            Long beforeId = invocation.getArgument(0);
            return orderRows.values().stream()
                    .filter(row -> row.getSellerRemark() != null && !row.getSellerRemark().isEmpty()
                            && !"SUCCESS".equals(row.getRentalPeriodStatus())
                            && (beforeId == null || row.getId() < beforeId))
                    .sorted(Comparator.comparing(XianyuOrderDO::getId).reversed())
                    .map(XianyuOrderRemarkAiRepeatSyncTest::copy).toList();
        });
        when(mapper.updateEffectivePlanById(any(), any(), any(), any(), any(), any())).thenAnswer(invocation -> {
            XianyuOrderDO row = orderRows.get(invocation.getArgument(0));
            row.setBillableStartDate(invocation.getArgument(1));
            row.setBillableEndDate(invocation.getArgument(2));
            row.setShipDate(invocation.getArgument(3));
            row.setReceiveDate(invocation.getArgument(4));
            row.setReturnDate(invocation.getArgument(5));
            return 1;
        });
        return mapper;
    }

    private XianyuOrderRemarkAiAttemptMapper statefulAttemptMapper() {
        XianyuOrderRemarkAiAttemptMapper mapper = mock(XianyuOrderRemarkAiAttemptMapper.class);
        when(mapper.selectById(any())).thenAnswer(invocation -> {
            XianyuOrderRemarkAiAttemptDO row = attemptRows.get(invocation.getArgument(0));
            return row == null ? null : BeanUtil.copyProperties(row, XianyuOrderRemarkAiAttemptDO.class);
        });
        doAnswer(invocation -> {
            XianyuOrderRemarkAiAttemptDO row = invocation.getArgument(1);
            row.setTenantId(invocation.getArgument(0));
            attemptRows.put(row.getXianyuOrderId(), row);
            return null;
        }).when(mapper).upsert(anyLong(), any(XianyuOrderRemarkAiAttemptDO.class));
        return mapper;
    }

    private static XianyuOrderDO copy(XianyuOrderDO row) {
        return row == null ? null : BeanUtil.copyProperties(row, XianyuOrderDO.class);
    }

    private static final class CountingChatModel implements ChatModel {

        private final List<Prompt> prompts = new ArrayList<>();
        private Supplier<String> answer = () -> INSUFFICIENT;
        private Supplier<RuntimeException> failure;
        private Runnable whileCalling = () -> { };

        void answer(Supplier<String> next) {
            answer = next;
            failure = null;
        }

        void fail(Supplier<RuntimeException> next) {
            failure = next;
        }

        void whileCalling(Runnable next) {
            whileCalling = next;
        }

        int calls() {
            return prompts.size();
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            prompts.add(prompt);
            whileCalling.run();
            if (failure != null) {
                throw failure.get();
            }
            return new ChatResponse(List.of(new Generation(new AssistantMessage(answer.get()))));
        }

    }

    private static final class MutableClock extends Clock {

        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            MutableClock parent = this;
            return new Clock() {
                @Override
                public ZoneId getZone() {
                    return zone;
                }

                @Override
                public Clock withZone(ZoneId other) {
                    return parent.withZone(other);
                }

                @Override
                public Instant instant() {
                    return parent.instant();
                }
            };
        }

        @Override
        public Instant instant() {
            return now;
        }

    }

}
