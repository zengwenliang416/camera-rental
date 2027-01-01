package cn.iocoder.yudao.module.rental.service.admin;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.rental.controller.admin.xianyu.vo.XianyuOrderPageReqVO;
import cn.iocoder.yudao.module.rental.controller.admin.xianyu.vo.XianyuOrderSyncReqVO;
import cn.iocoder.yudao.module.rental.controller.admin.xianyu.vo.XianyuOrderRespVO;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalDeviceAssignmentDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalOrderDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalOrderItemDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.xianyu.XianyuOrderDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.xianyu.XianyuShopDO;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalDeviceAssignmentMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalOrderMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalOrderItemMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.xianyu.XianyuOrderMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.xianyu.XianyuOrderRemarkHistoryMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.xianyu.XianyuOrderRentalPeriodEntryMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.xianyu.XianyuShopMapper;
import cn.iocoder.yudao.module.rental.integration.xianyu.service.XianyuOrderSyncService;
import cn.iocoder.yudao.module.rental.service.reconciliation.RentalChannelOrderReconciliationService;
import cn.iocoder.yudao.module.system.api.user.AdminUserApi;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_SHOP_AUTHORIZATION_INVALID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class XianyuOrderAdminServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @BeforeEach
    void setTenantContext() {
        TenantContextHolder.setTenantId(9L);
    }

    @AfterEach
    void clearTenantContext() {
        TenantContextHolder.clear();
    }

    @Test
    void orderPageExposesCompleteCustomerFieldsButNotRawPayloads() throws Exception {
        XianyuOrderMapper orderMapper = mock(XianyuOrderMapper.class);
        RentalOrderMapper rentalOrderMapper = mock(RentalOrderMapper.class);
        XianyuOrderDO order = XianyuOrderDO.builder()
                .id(1L)
                .shopId(2L)
                .externalOrderId("3364202298717566229")
                .xgjProductId("xgj-product-1")
                .xianyuItemId("xianyu-item-1")
                .xgjSkuId("xgj-sku-1")
                .xianyuSkuId("xianyu-sku-1")
                .orderStatus("22")
                .payAmount(100L)
                .currency("CNY")
                .conversionStatus("PENDING")
                .sellerRemark("测试备注：发货7.25/收货7.26/发回8.02")
                .billableStartDate(LocalDate.of(2026, 7, 27))
                .billableEndDate(LocalDate.of(2026, 8, 2))
                .rentalPeriodStatus("SUCCESS")
                .orderTime(LocalDateTime.of(2026, 7, 25, 12, 0))
                .receiverName("测试收货人")
                .receiverMobile("19900000000")
                .receiverAddress("测试省测试市测试区测试路1号")
                .detailJson("{"
                        + "\"receiver_mobile\":\"19900000000\","
                        + "\"receiver_name\":\"测试收货人\","
                        + "\"prov_name\":\"测试省\","
                        + "\"city_name\":\"测试市\","
                        + "\"area_name\":\"测试区\","
                        + "\"town_name\":\"\","
                        + "\"address\":\"测试路1号\","
                        + "\"pay_no\":\"202600000000000000\","
                        + "\"waybill_no\":\"SF1234567890\","
                        + "\"buyer_nick\":\"private-buyer\""
                        + "}")
                .goodsJson("{\"images\":[\"secret\"]}")
                .payNo("202600000000000000")
                .waybillNo("SF1234567890")
                .buyerNick("private-buyer")
                .build();
        XianyuOrderPageReqVO pageParam = new XianyuOrderPageReqVO();
        when(orderMapper.selectAdminPage(pageParam))
                .thenReturn(new PageResult<>(List.of(order), 1L));
        XianyuOrderAdminService service = new XianyuOrderAdminService(
                orderMapper,
                mock(XianyuShopMapper.class),
                rentalOrderMapper,
                mock(RentalOrderItemMapper.class),
                mock(RentalDeviceAssignmentMapper.class),
                mock(XianyuOrderSyncService.class),
                mock(RentalChannelOrderReconciliationService.class),
                mock(XianyuOrderRentalPeriodEntryMapper.class),
                mock(XianyuOrderRemarkHistoryMapper.class),
                mock(AdminUserApi.class));

        PageResult<XianyuOrderRespVO> page = service.getOrderPage(pageParam);
        XianyuOrderRespVO vo = page.getList().get(0);
        String json = objectMapper.writeValueAsString(vo);

        // Authorized management order queries return the persisted customer snapshot.
        assertEquals("3364202298717566229", vo.getExternalOrderId());
        assertEquals("xgj-product-1", vo.getXgjProductId());
        assertEquals("xianyu-item-1", vo.getXianyuItemId());
        assertEquals("xgj-sku-1", vo.getXgjSkuId());
        assertEquals("xianyu-sku-1", vo.getXianyuSkuId());
        assertEquals("测试收货人", vo.getReceiverName());
        assertEquals("19900000000", vo.getReceiverMobile());
        assertEquals("测试省测试市测试区测试路1号", vo.getReceiverAddress());
        assertEquals("测试备注：发货7.25/收货7.26/发回8.02", vo.getSellerRemark());
        assertEquals(LocalDate.of(2026, 7, 27), vo.getBillableStartDate());
        assertEquals(LocalDate.of(2026, 8, 2), vo.getBillableEndDate());
        assertEquals("SUCCESS", vo.getRentalPeriodStatus());
        assertTrue(json.contains("3364202298717566229"));
        assertTrue(json.contains("19900000000"));
        assertTrue(json.contains("测试路1号"));
        assertTrue(json.contains("测试备注"));
        assertEquals("private-buyer", vo.getBuyerNick());
        assertTrue(json.contains("private-buyer"));

        // Raw blobs and non-shipping secrets stay out of list VO.
        assertFalse(json.contains("detailJson"));
        assertFalse(json.contains("goodsJson"));
        assertFalse(json.contains("202600000000000000"));
        assertEquals("SF1234567890", vo.getWaybillNo());
    }

    @Test
    void manualSyncMustRejectExpiredShopAuthorizationBeforeRemoteAccess() {
        XianyuOrderMapper orderMapper = mock(XianyuOrderMapper.class);
        XianyuShopMapper shopMapper = mock(XianyuShopMapper.class);
        XianyuOrderSyncService syncService = mock(XianyuOrderSyncService.class);
        when(shopMapper.selectByTenantIdAndId(9L, 2L)).thenReturn(XianyuShopDO.builder()
                .id(2L)
                .authorizeId("88")
                .authorizationStatus("VALID")
                .authorizationExpiresAt(LocalDateTime.of(2026, 7, 23, 23, 59))
                .build());
        XianyuOrderAdminService service = new XianyuOrderAdminService(
                orderMapper,
                shopMapper,
                mock(RentalOrderMapper.class),
                mock(RentalOrderItemMapper.class),
                mock(RentalDeviceAssignmentMapper.class),
                syncService,
                mock(RentalChannelOrderReconciliationService.class),
                mock(XianyuOrderRentalPeriodEntryMapper.class),
                mock(XianyuOrderRemarkHistoryMapper.class),
                mock(AdminUserApi.class));
        XianyuOrderSyncReqVO reqVO = new XianyuOrderSyncReqVO();
        reqVO.setShopId(2L);

        ServiceException exception = assertThrows(ServiceException.class, () -> service.syncPage(reqVO));

        assertEquals(XIANYU_SHOP_AUTHORIZATION_INVALID.getCode(), exception.getCode());
    }

    @Test
    void orderPagePrefersConvertedRentalOrderPeriod() {
        XianyuOrderMapper orderMapper = mock(XianyuOrderMapper.class);
        RentalOrderMapper rentalOrderMapper = mock(RentalOrderMapper.class);
        XianyuOrderDO order = XianyuOrderDO.builder()
                .id(1L)
                .shopId(2L)
                .externalOrderId("3364202298717566229")
                .orderStatus("22")
                .payAmount(100L)
                .currency("CNY")
                .conversionStatus("CONVERTED")
                .rentalOrderId(99L)
                .sellerRemark("bad remark")
                .orderTime(LocalDateTime.of(2026, 7, 25, 12, 0))
                .build();
        XianyuOrderPageReqVO pageParam = new XianyuOrderPageReqVO();
        when(orderMapper.selectAdminPage(pageParam)).thenReturn(new PageResult<>(List.of(order), 1L));
        when(rentalOrderMapper.selectByIds(List.of(99L))).thenReturn(List.of(RentalOrderDO.builder()
                .id(99L)
                .billableStartDate(LocalDate.of(2026, 8, 1))
                .billableEndDate(LocalDate.of(2026, 8, 5))
                .build()));
        XianyuOrderAdminService service = new XianyuOrderAdminService(
                orderMapper,
                mock(XianyuShopMapper.class),
                rentalOrderMapper,
                mock(RentalOrderItemMapper.class),
                mock(RentalDeviceAssignmentMapper.class),
                mock(XianyuOrderSyncService.class),
                mock(RentalChannelOrderReconciliationService.class),
                mock(XianyuOrderRentalPeriodEntryMapper.class),
                mock(XianyuOrderRemarkHistoryMapper.class),
                mock(AdminUserApi.class));

        XianyuOrderRespVO vo = service.getOrderPage(pageParam).getList().get(0);

        assertEquals(LocalDate.of(2026, 8, 1), vo.getBillableStartDate());
        assertEquals(LocalDate.of(2026, 8, 5), vo.getBillableEndDate());
        assertEquals("SUCCESS", vo.getRentalPeriodStatus());
        verify(rentalOrderMapper, times(1)).selectByIds(List.of(99L));
        verify(rentalOrderMapper, never()).selectById(99L);
    }

    @Test
    void orderPageUsesPersistedReceiverSnapshotAfterShipment() {
        XianyuOrderMapper orderMapper = mock(XianyuOrderMapper.class);
        XianyuOrderDO order = XianyuOrderDO.builder()
                .id(69L)
                .shopId(3L)
                .externalOrderId("test-order-6425")
                .orderStatus("21")
                .payAmount(14000L)
                .currency("CNY")
                .conversionStatus("REVIEW_REQUIRED")
                .receiverName("测试收货人")
                .receiverMobile("19900000000")
                .receiverAddress("测试省测试市测试地址")
                .detailJson("{\"order_no\":\"test-order-6425\",\"order_status\":21}")
                .build();
        XianyuOrderPageReqVO pageParam = new XianyuOrderPageReqVO();
        when(orderMapper.selectAdminPage(pageParam)).thenReturn(new PageResult<>(List.of(order), 1L));
        XianyuOrderAdminService service = new XianyuOrderAdminService(
                orderMapper,
                mock(XianyuShopMapper.class),
                mock(RentalOrderMapper.class),
                mock(RentalOrderItemMapper.class),
                mock(RentalDeviceAssignmentMapper.class),
                mock(XianyuOrderSyncService.class),
                mock(RentalChannelOrderReconciliationService.class),
                mock(XianyuOrderRentalPeriodEntryMapper.class),
                mock(XianyuOrderRemarkHistoryMapper.class),
                mock(AdminUserApi.class));

        XianyuOrderRespVO vo = service.getOrderPage(pageParam).getList().get(0);

        assertEquals("测试收货人", vo.getReceiverName());
        assertEquals("19900000000", vo.getReceiverMobile());
        assertEquals("测试省测试市测试地址", vo.getReceiverAddress());
    }

    @Test
    void orderPageIncludesRentalItemAssignmentAndWaybill() {
        XianyuOrderMapper orderMapper = mock(XianyuOrderMapper.class);
        RentalOrderItemMapper itemMapper = mock(RentalOrderItemMapper.class);
        RentalDeviceAssignmentMapper assignmentMapper = mock(RentalDeviceAssignmentMapper.class);
        XianyuOrderDO order = XianyuOrderDO.builder()
                .id(69L)
                .shopId(3L)
                .externalOrderId("test-order-6425")
                .orderStatus("21")
                .payAmount(14000L)
                .currency("CNY")
                .conversionStatus("CONVERTED")
                .rentalOrderId(99L)
                .waybillNo("SF1234567890")
                .build();
        RentalOrderItemDO item = RentalOrderItemDO.builder()
                .id(100L)
                .rentalOrderId(99L)
                .equipmentModelCode("POCKET4")
                .quantity(1)
                .occupyStartDate(LocalDate.of(2026, 7, 28))
                .occupyEndDateExclusive(LocalDate.of(2026, 8, 6))
                .build();
        XianyuOrderPageReqVO pageParam = new XianyuOrderPageReqVO();
        when(orderMapper.selectAdminPage(pageParam)).thenReturn(new PageResult<>(List.of(order), 1L));
        when(itemMapper.selectListByRentalOrderIds(List.of(99L))).thenReturn(List.of(item));
        when(assignmentMapper.selectActiveListByRentalOrderIds(List.of(99L))).thenReturn(List.of(
                RentalDeviceAssignmentDO.builder()
                        .id(200L)
                        .rentalOrderId(99L)
                        .rentalOrderItemId(100L)
                        .deviceId(300L)
                        .status("DISPATCHED")
                        .build()));
        XianyuOrderAdminService service = new XianyuOrderAdminService(
                orderMapper,
                mock(XianyuShopMapper.class),
                mock(RentalOrderMapper.class),
                itemMapper,
                assignmentMapper,
                mock(XianyuOrderSyncService.class),
                mock(RentalChannelOrderReconciliationService.class),
                mock(XianyuOrderRentalPeriodEntryMapper.class),
                mock(XianyuOrderRemarkHistoryMapper.class),
                mock(AdminUserApi.class));

        XianyuOrderRespVO vo = service.getOrderPage(pageParam).getList().get(0);

        assertEquals("SF1234567890", vo.getWaybillNo());
        assertEquals(100L, vo.getRentalOrderItemId());
        assertEquals("POCKET4", vo.getEquipmentModelCode());
        assertEquals(1, vo.getRentalQuantity());
        assertEquals(LocalDate.of(2026, 7, 28), vo.getOccupyStartDate());
        assertEquals(LocalDate.of(2026, 8, 6), vo.getOccupyEndDateExclusive());
        assertEquals(List.of(300L), vo.getAssignedDeviceIds());
    }

    @Test
    void orderPageUsesChannelLogisticsDatesBeforeRentalConversion() {
        XianyuOrderMapper orderMapper = mock(XianyuOrderMapper.class);
        XianyuOrderDO order = XianyuOrderDO.builder()
                .id(69L)
                .shopId(3L)
                .externalOrderId("test-order-6425")
                .orderStatus("12")
                .payAmount(14000L)
                .currency("CNY")
                .conversionStatus("REVIEW_REQUIRED")
                .billableStartDate(LocalDate.of(2026, 7, 29))
                .billableEndDate(LocalDate.of(2026, 8, 5))
                .rentalPeriodStatus("SUCCESS")
                .shipDate(LocalDate.of(2026, 7, 28))
                .returnDate(LocalDate.of(2026, 8, 5))
                .build();
        XianyuOrderPageReqVO pageParam = new XianyuOrderPageReqVO();
        when(orderMapper.selectAdminPage(pageParam)).thenReturn(new PageResult<>(List.of(order), 1L));
        XianyuOrderAdminService service = new XianyuOrderAdminService(
                orderMapper,
                mock(XianyuShopMapper.class),
                mock(RentalOrderMapper.class),
                mock(RentalOrderItemMapper.class),
                mock(RentalDeviceAssignmentMapper.class),
                mock(XianyuOrderSyncService.class),
                mock(RentalChannelOrderReconciliationService.class),
                mock(XianyuOrderRentalPeriodEntryMapper.class),
                mock(XianyuOrderRemarkHistoryMapper.class),
                mock(AdminUserApi.class));

        XianyuOrderRespVO vo = service.getOrderPage(pageParam).getList().get(0);

        assertEquals(LocalDate.of(2026, 7, 28), vo.getShipDate());
        assertEquals(LocalDate.of(2026, 7, 28), vo.getOccupyStartDate());
        assertEquals(LocalDate.of(2026, 8, 6), vo.getOccupyEndDateExclusive());
        assertNull(vo.getRentalOrderItemId());
        assertEquals(List.of(), vo.getAssignedDeviceIds());
    }

    @Test
    void orderPageFillsMappedModelCodeForUnconvertedOrder() {
        XianyuOrderMapper orderMapper = mock(XianyuOrderMapper.class);
        RentalChannelOrderReconciliationService reconciliationService =
                mock(RentalChannelOrderReconciliationService.class);
        XianyuOrderDO order = XianyuOrderDO.builder()
                .id(69L)
                .shopId(3L)
                .externalOrderId("test-order-6425")
                .xianyuItemId("item-1")
                .xgjSkuId("sku-1")
                .orderStatus("12")
                .payAmount(14000L)
                .currency("CNY")
                .conversionStatus("PENDING")
                .build();
        XianyuOrderPageReqVO pageParam = new XianyuOrderPageReqVO();
        when(orderMapper.selectAdminPage(pageParam)).thenReturn(new PageResult<>(List.of(order), 1L));
        when(reconciliationService.resolveDisplayModelCodes(List.of(order)))
                .thenReturn(Map.of(69L, "A7M4"));
        XianyuOrderAdminService service = new XianyuOrderAdminService(
                orderMapper,
                mock(XianyuShopMapper.class),
                mock(RentalOrderMapper.class),
                mock(RentalOrderItemMapper.class),
                mock(RentalDeviceAssignmentMapper.class),
                mock(XianyuOrderSyncService.class),
                reconciliationService,
                mock(XianyuOrderRentalPeriodEntryMapper.class),
                mock(XianyuOrderRemarkHistoryMapper.class),
                mock(AdminUserApi.class));

        XianyuOrderRespVO vo = service.getOrderPage(pageParam).getList().get(0);

        assertNull(vo.getRentalOrderItemId());
        assertEquals("A7M4", vo.getEquipmentModelCode());
    }

}
