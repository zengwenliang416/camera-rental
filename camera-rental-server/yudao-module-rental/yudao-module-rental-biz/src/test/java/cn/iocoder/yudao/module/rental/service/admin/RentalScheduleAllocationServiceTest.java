package cn.iocoder.yudao.module.rental.service.admin;

import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalPendingAllocationOrderRespVO;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalPendingAllocationPageReqVO;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalOrderDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalOrderItemDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.xianyu.XianyuOrderDO;
import cn.iocoder.yudao.module.rental.dal.mysql.logistics.RentalDeliveryDeviceRelMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.logistics.RentalDeliveryMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalDeviceAssignmentMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalDeviceMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalOrderItemMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalOrderMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalScheduleAllocationMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalScheduleMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.xianyu.XianyuOrderMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RentalScheduleAllocationServiceTest {

    private RentalScheduleAllocationMapper allocationMapper;
    private RentalOrderItemMapper orderItemMapper;
    private RentalDeviceAssignmentMapper assignmentMapper;
    private XianyuOrderMapper xianyuOrderMapper;
    private RentalScheduleAllocationService service;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(9L);
        allocationMapper = mock(RentalScheduleAllocationMapper.class);
        RentalOrderMapper orderMapper = mock(RentalOrderMapper.class);
        orderItemMapper = mock(RentalOrderItemMapper.class);
        xianyuOrderMapper = mock(XianyuOrderMapper.class);
        RentalDeviceMapper deviceMapper = mock(RentalDeviceMapper.class);
        assignmentMapper = mock(RentalDeviceAssignmentMapper.class);
        RentalScheduleMapper scheduleMapper = mock(RentalScheduleMapper.class);
        RentalDeliveryMapper deliveryMapper = mock(RentalDeliveryMapper.class);
        RentalDeliveryDeviceRelMapper deliveryRelationMapper = mock(RentalDeliveryDeviceRelMapper.class);
        service = new RentalScheduleAllocationService(allocationMapper, orderMapper, orderItemMapper,
                xianyuOrderMapper, deviceMapper, assignmentMapper, scheduleMapper, deliveryMapper,
                deliveryRelationMapper);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    void shouldExposeRealExternalOrderNumberForPendingAllocation() {
        RentalOrderDO order = RentalOrderDO.builder()
                .id(501L)
                .orderNo("XY-0000000000000000501")
                .channelOrderId(601L)
                .sourceType("XIANYU")
                .sourceOrderId("7:3892746501234567890")
                .status("PENDING_ALLOCATION")
                .billableStartDate(LocalDate.of(2026, 8, 10))
                .billableEndDate(LocalDate.of(2026, 8, 12))
                .build();
        order.setTenantId(9L);
        RentalOrderItemDO item = RentalOrderItemDO.builder()
                .id(701L)
                .rentalOrderId(501L)
                .equipmentModelCode("P4P")
                .quantity(1)
                .occupyStartDate(LocalDate.of(2026, 8, 9))
                .occupyEndDateExclusive(LocalDate.of(2026, 8, 14))
                .build();
        item.setTenantId(9L);
        XianyuOrderDO channelOrder = XianyuOrderDO.builder()
                .id(601L)
                .externalOrderId("3892746501234567890")
                .goodsTitle("大疆 Pocket 4 免押租赁")
                .build();
        channelOrder.setTenantId(9L);

        when(allocationMapper.countPendingAllocationOrders(eq(9L), any(), any())).thenReturn(1L);
        when(allocationMapper.selectPendingAllocationOrders(eq(9L), any(), any(), eq(0L), eq(10)))
                .thenReturn(List.of(order));
        when(orderItemMapper.selectListByRentalOrderIds(List.of(501L))).thenReturn(List.of(item));
        when(assignmentMapper.selectActiveListByRentalOrderIds(List.of(501L))).thenReturn(List.of());
        when(xianyuOrderMapper.selectByIds(List.of(601L))).thenReturn(List.of(channelOrder));

        RentalPendingAllocationPageReqVO request = new RentalPendingAllocationPageReqVO();
        request.setPageNo(1);
        request.setPageSize(10);
        PageResult<RentalPendingAllocationOrderRespVO> result = service.getPendingAllocationPage(request);

        assertEquals(1L, result.getTotal());
        assertEquals("3892746501234567890", result.getList().get(0).getExternalOrderNo());
        assertEquals("大疆 Pocket 4 免押租赁", result.getList().get(0).getGoodsTitle());
        assertEquals("XY-0000000000000000501", result.getList().get(0).getOrderNo());
        assertEquals(LocalDate.of(2026, 8, 9), result.getList().get(0).getOccupyStartDate());
        assertEquals(LocalDate.of(2026, 8, 14), result.getList().get(0).getOccupyEndDateExclusive());
    }

    @Test
    void shouldListPendingOrdersWhenNoOrderOnThePageHasAChannelOrder() {
        RentalOrderDO first = offlineOrder(511L, "OFF-511");
        RentalOrderDO second = offlineOrder(512L, "OFF-512");
        when(allocationMapper.countPendingAllocationOrders(eq(9L), any(), any())).thenReturn(2L);
        when(allocationMapper.selectPendingAllocationOrders(eq(9L), any(), any(), eq(0L), eq(100)))
                .thenReturn(List.of(first, second));
        when(orderItemMapper.selectListByRentalOrderIds(List.of(511L, 512L)))
                .thenReturn(List.of(pendingItem(711L, 511L, 1), pendingItem(712L, 512L, 2)));
        when(assignmentMapper.selectActiveListByRentalOrderIds(List.of(511L, 512L))).thenReturn(List.of());

        PageResult<RentalPendingAllocationOrderRespVO> result = service.getPendingAllocationPage(firstPage(100));

        assertEquals(2L, result.getTotal());
        assertEquals(List.of("OFF-511", "OFF-512"),
                result.getList().stream().map(RentalPendingAllocationOrderRespVO::getOrderNo).toList());
        assertEquals(List.of(1, 2),
                result.getList().stream().map(RentalPendingAllocationOrderRespVO::getRemainingQuantity).toList());
        assertNull(result.getList().get(0).getExternalOrderNo());
        assertNull(result.getList().get(1).getGoodsTitle());
    }

    @Test
    void shouldListOrdersWithAndWithoutChannelOrderOnTheSamePage() {
        RentalOrderDO channel = offlineOrder(521L, "XY-521");
        channel.setChannelOrderId(621L);
        channel.setSourceType("XIANYU");
        RentalOrderDO offline = offlineOrder(522L, "OFF-522");
        XianyuOrderDO channelOrder = XianyuOrderDO.builder()
                .id(621L)
                .externalOrderId("3892746501234567621")
                .goodsTitle("索尼 A7M4 租赁")
                .build();
        channelOrder.setTenantId(9L);
        when(allocationMapper.countPendingAllocationOrders(eq(9L), any(), any())).thenReturn(2L);
        when(allocationMapper.selectPendingAllocationOrders(eq(9L), any(), any(), eq(0L), eq(100)))
                .thenReturn(List.of(channel, offline));
        when(orderItemMapper.selectListByRentalOrderIds(List.of(521L, 522L)))
                .thenReturn(List.of(pendingItem(721L, 521L, 1), pendingItem(722L, 522L, 1)));
        when(assignmentMapper.selectActiveListByRentalOrderIds(List.of(521L, 522L))).thenReturn(List.of());
        when(xianyuOrderMapper.selectByIds(List.of(621L))).thenReturn(List.of(channelOrder));

        PageResult<RentalPendingAllocationOrderRespVO> result = service.getPendingAllocationPage(firstPage(100));

        assertEquals(List.of("XY-521", "OFF-522"),
                result.getList().stream().map(RentalPendingAllocationOrderRespVO::getOrderNo).toList());
        assertEquals("3892746501234567621", result.getList().get(0).getExternalOrderNo());
        assertEquals("索尼 A7M4 租赁", result.getList().get(0).getGoodsTitle());
        assertNull(result.getList().get(1).getExternalOrderNo());
        assertNull(result.getList().get(1).getGoodsTitle());
    }

    private static RentalOrderDO offlineOrder(Long id, String orderNo) {
        RentalOrderDO order = RentalOrderDO.builder()
                .id(id)
                .orderNo(orderNo)
                .sourceType("OFFLINE")
                .status("PENDING_ALLOCATION")
                .billableStartDate(LocalDate.of(2026, 12, 26))
                .billableEndDate(LocalDate.of(2026, 12, 27))
                .build();
        order.setTenantId(9L);
        return order;
    }

    private static RentalOrderItemDO pendingItem(Long id, Long orderId, int quantity) {
        RentalOrderItemDO item = RentalOrderItemDO.builder()
                .id(id)
                .rentalOrderId(orderId)
                .equipmentModelCode("A7M4")
                .quantity(quantity)
                .occupyStartDate(LocalDate.of(2026, 12, 25))
                .occupyEndDateExclusive(LocalDate.of(2026, 12, 29))
                .build();
        item.setTenantId(9L);
        return item;
    }

    private static RentalPendingAllocationPageReqVO firstPage(int pageSize) {
        RentalPendingAllocationPageReqVO request = new RentalPendingAllocationPageReqVO();
        request.setPageNo(1);
        request.setPageSize(pageSize);
        return request;
    }
}
