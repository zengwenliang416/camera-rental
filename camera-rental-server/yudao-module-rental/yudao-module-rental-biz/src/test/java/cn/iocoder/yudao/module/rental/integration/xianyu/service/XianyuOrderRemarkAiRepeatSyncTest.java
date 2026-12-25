package cn.iocoder.yudao.module.rental.integration.xianyu.service;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.bean.copier.CopyOptions;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.ai.dal.dataobject.model.AiModelDO;
import cn.iocoder.yudao.module.ai.service.model.AiModelService;
import cn.iocoder.yudao.module.rental.dal.dataobject.xianyu.XianyuOrderDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.xianyu.XianyuRawPayloadDO;
import cn.iocoder.yudao.module.rental.dal.mysql.xianyu.XianyuOrderMapper;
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
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class XianyuOrderRemarkAiRepeatSyncTest {

    private static final long SHOP_ID = 7L;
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
    private final CountingChatModel chatModel = new CountingChatModel();
    private final AiModelDO model = AiModelDO.builder()
            .id(1L).model("fake-chat-model").platform("OpenAI").temperature(0.0).maxTokens(512).build();
    private XianyuOrderMapper orderMapper;
    private XianyuRawPayloadMapper rawPayloadMapper;
    private RentalChannelOrderReconciliationService reconciliationService;
    private AiModelService aiModelService;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(9L);
        orderMapper = statefulOrderMapper();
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
            service.persistOrderDetail(SHOP_ID, detail("FAKE-1", "客户说下周再来取机，日期还没定"));
        }

        assertEquals(1, chatModel.calls());
        assertEquals("PENDING", onlyOrder().getRemarkParseStatus());
        assertEquals("RULE", onlyOrder().getRemarkParseSource());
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
                new RentalRemarkPlanChangeClassifier(),
                Clock.fixed(Instant.parse("2026-12-25T12:00:00Z"), ZoneOffset.UTC));
    }

    private static String detail(String orderNo, String remark) {
        return """
                {"code":0,"data":{"order_no":"%s","order_status":22,"pay_amount":12800,
                "seller_remark":"%s","order_time":1797732000,"create_time":1797732000,
                "update_time":1797735600,"goods":{"product_id":"fake-product","item_id":"fake-item"}}}"""
                .formatted(orderNo, remark);
    }

    private XianyuOrderDO onlyOrder() {
        assertEquals(1, orderRows.size());
        return orderRows.values().iterator().next();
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

    private static XianyuOrderDO copy(XianyuOrderDO row) {
        return row == null ? null : BeanUtil.copyProperties(row, XianyuOrderDO.class);
    }

    private static final class CountingChatModel implements ChatModel {

        private final List<Prompt> prompts = new ArrayList<>();
        private Supplier<String> answer = () -> INSUFFICIENT;

        void answer(Supplier<String> next) {
            answer = next;
        }

        int calls() {
            return prompts.size();
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            prompts.add(prompt);
            return new ChatResponse(List.of(new Generation(new AssistantMessage(answer.get()))));
        }

    }

}
