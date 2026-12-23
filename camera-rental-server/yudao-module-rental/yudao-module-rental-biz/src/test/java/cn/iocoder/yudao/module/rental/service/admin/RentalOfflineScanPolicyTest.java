package cn.iocoder.yudao.module.rental.service.admin;

import cn.iocoder.yudao.module.rental.enums.rental.RentalDeviceLockTypeEnum;
import cn.iocoder.yudao.module.rental.service.admin.RentalOfflineScanDecision.Action;
import cn.iocoder.yudao.module.rental.service.admin.RentalOfflineScanDecision.BlockReason;
import cn.iocoder.yudao.module.rental.service.admin.RentalOfflineScanDecision.OrderPeriod;
import cn.iocoder.yudao.module.rental.service.admin.RentalOfflineScanPolicy.Assignment;
import cn.iocoder.yudao.module.rental.service.admin.RentalOfflineScanPolicy.Facts;
import cn.iocoder.yudao.module.rental.service.admin.RentalOfflineScanPolicy.Lock;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RentalOfflineScanPolicyTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);

    @Test
    void availableDeviceWithoutOrdersCanBeCheckedOut() {
        RentalOfflineScanDecision decision = decide("AVAILABLE", true, false, List.of(), List.of());

        assertEquals(Action.CHECKOUT, decision.action());
        assertNull(decision.blockReason());
        assertNull(decision.upcoming());
        assertTrue(decision.orders().isEmpty());
    }

    @Test
    void deviceCheckedOutOfflineIsOfferedCheckinBeforeAnyOtherRule() {
        RentalOfflineScanDecision decision = decide("RENTED", false, true,
                List.of(assigned(7L, "OFF-7", TODAY.plusDays(2), TODAY.plusDays(5))),
                List.of(lock(RentalDeviceLockTypeEnum.MANUAL_HOLD)));

        assertEquals(Action.CHECKIN, decision.action());
        assertNull(decision.blockReason());
    }

    @Test
    void disabledDeviceIsBlocked() {
        RentalOfflineScanDecision decision = decide("AVAILABLE", false, false, List.of(), List.of());

        assertBlocked(decision, BlockReason.DISABLED, "设备已停用");
    }

    @Test
    void deviceDispatchedForAnOrderMustGoThroughOrderReturn() {
        for (String status : List.of("DISPATCHED", "DISPATCHED_PENDING_PLAN")) {
            RentalOfflineScanDecision decision = decide("RENTED", true, false,
                    List.of(new Assignment(7L, "XY-7", status, TODAY.minusDays(1), TODAY.plusDays(3))), List.of());

            assertBlocked(decision, BlockReason.ORDER_RENTED, "这是订单 XY-7 的设备，请走订单回仓");
            assertEquals(List.of(new OrderPeriod(7L, "XY-7", TODAY.minusDays(1), TODAY.plusDays(3))),
                    decision.orders());
        }
    }

    @Test
    void assignmentWhoseOccupancyHasStartedBlocksWithOrderNoAndInclusivePeriod() {
        RentalOfflineScanDecision startsToday = decide("AVAILABLE", true, false,
                List.of(assigned(7L, "XY-7", TODAY, TODAY.plusDays(3))), List.of());

        assertBlocked(startsToday, BlockReason.ORDER_OCCUPIED,
                "设备已被订单 XY-7（2026-12-23～2026-12-25）占用，不能线下出库");
        assertEquals(List.of(new OrderPeriod(7L, "XY-7", TODAY, TODAY.plusDays(3))), startsToday.orders());
    }

    @Test
    void everyOccupyingOrderIsNamedAndAMissingOrderNoFallsBackToItsId() {
        RentalOfflineScanDecision decision = decide("AVAILABLE", true, false,
                List.of(assigned(7L, "XY-7", TODAY, TODAY.plusDays(3)), assigned(8L, null, null, null)), List.of());

        assertBlocked(decision, BlockReason.ORDER_OCCUPIED,
                "设备已被订单 XY-7（2026-12-23～2026-12-25）、#8（时间待定）占用，不能线下出库");
        assertEquals(2, decision.orders().size());
    }

    @Test
    void assignmentWithoutEffectiveScheduleBlocksWithPendingPeriod() {
        RentalOfflineScanDecision decision = decide("AVAILABLE", true, false,
                List.of(assigned(7L, "XY-7", null, null)), List.of());

        assertBlocked(decision, BlockReason.ORDER_OCCUPIED, "设备已被订单 XY-7（时间待定）占用，不能线下出库");
    }

    @Test
    void activeOrderHoldBlocksWithLockPeriod() {
        RentalOfflineScanDecision decision = decide("AVAILABLE", true, false, List.of(),
                List.of(new Lock(RentalDeviceLockTypeEnum.ORDER_HOLD, 9L, "XY-9", TODAY, TODAY.plusDays(1))));

        assertBlocked(decision, BlockReason.ORDER_OCCUPIED,
                "设备已被订单 XY-9（2026-12-23～2026-12-24）占用，不能线下出库");
        assertEquals(List.of(new OrderPeriod(9L, "XY-9", TODAY, TODAY.plusDays(2))), decision.orders());
    }

    @Test
    void maintenanceStatusOrLockBlocks() {
        assertBlocked(decide("MAINTENANCE", true, false, List.of(), List.of()),
                BlockReason.MAINTENANCE, "维修中，请走原有复检，不能线下办理");
        assertBlocked(decide("AVAILABLE", true, false, List.of(),
                        List.of(lock(RentalDeviceLockTypeEnum.MAINTENANCE))),
                BlockReason.MAINTENANCE, "维修中，请走原有复检，不能线下办理");
    }

    @Test
    void offlineRepairAwaitingRestoreOffersRestoreInsteadOfCheckout() {
        RentalOfflineScanDecision decision = decideRepair("MAINTENANCE", List.of());

        assertEquals(Action.RESTORE, decision.action());
        assertNull(decision.blockReason());
        assertEquals("维修中：线下入库时报了问题，修好后可恢复可租", decision.message());
        assertNull(decision.upcoming());
    }

    @Test
    void offlineRepairAlreadyTakenIntoTheExistingInspectionIsNotRestorable() {
        assertBlocked(decideRepair("MAINTENANCE", List.of(lock(RentalDeviceLockTypeEnum.MAINTENANCE))),
                BlockReason.MAINTENANCE, "维修中，请走原有复检，不能线下办理");
        assertBlocked(decideRepair("MAINTENANCE", List.of(lock(RentalDeviceLockTypeEnum.RETURN_INSPECTION))),
                BlockReason.MAINTENANCE, "维修中，请走原有复检，不能线下办理");
    }

    @Test
    void offlineRepairRecordDoesNotMatterOnceTheDeviceLeftMaintenance() {
        assertEquals(Action.CHECKOUT, decideRepair("AVAILABLE", List.of()).action());
    }

    @Test
    void pendingInspectionBlocks() {
        assertBlocked(decide("AVAILABLE", true, false, List.of(),
                        List.of(lock(RentalDeviceLockTypeEnum.RETURN_INSPECTION))),
                BlockReason.INSPECTION_PENDING, "待检测，不能出库");
    }

    @Test
    void manualHoldBlocks() {
        assertBlocked(decide("AVAILABLE", true, false, List.of(),
                        List.of(lock(RentalDeviceLockTypeEnum.MANUAL_HOLD))),
                BlockReason.MANUAL_HOLD, "人工锁定中，不能出库");
    }

    @Test
    void rentedDeviceWithoutOfflineHandoverOrDispatchedOrderIsUnavailable() {
        assertBlocked(decide("RENTED", true, false, List.of(), List.of()),
                BlockReason.UNAVAILABLE, "设备状态为 RENTED，不能线下出库");
    }

    @Test
    void futureAssignmentsAllowCheckoutAndExposeTheEarliestOne() {
        RentalOfflineScanDecision decision = decide("AVAILABLE", true, false,
                List.of(assigned(8L, "XY-8", TODAY.plusDays(9), TODAY.plusDays(12)),
                        assigned(7L, "XY-7", TODAY.plusDays(1), TODAY.plusDays(4))),
                List.of());

        assertEquals(Action.CHECKOUT, decision.action());
        assertEquals(new OrderPeriod(7L, "XY-7", TODAY.plusDays(1), TODAY.plusDays(4)), decision.upcoming());
        assertTrue(decision.orders().isEmpty());
        assertTrue(decision.message().contains("XY-7"));
        assertTrue(decision.message().contains("2026-12-24"));
    }

    @Test
    void orderRulesWinOverDeviceConditionRules() {
        RentalOfflineScanDecision decision = decide("MAINTENANCE", true, false,
                List.of(assigned(7L, "XY-7", TODAY.minusDays(2), TODAY.plusDays(1))),
                List.of(lock(RentalDeviceLockTypeEnum.MAINTENANCE)));

        assertEquals(BlockReason.ORDER_OCCUPIED, decision.blockReason());
    }

    private static RentalOfflineScanDecision decide(String deviceStatus, boolean enabled, boolean checkedOutOffline,
                                                    List<Assignment> assignments, List<Lock> locks) {
        return RentalOfflineScanPolicy.decide(
                new Facts(enabled, deviceStatus, checkedOutOffline, false, assignments, locks, TODAY));
    }

    private static RentalOfflineScanDecision decideRepair(String deviceStatus, List<Lock> locks) {
        return RentalOfflineScanPolicy.decide(
                new Facts(true, deviceStatus, false, true, List.of(), locks, TODAY));
    }

    private static Assignment assigned(Long orderId, String orderNo, LocalDate start, LocalDate endExclusive) {
        return new Assignment(orderId, orderNo, "ASSIGNED", start, endExclusive);
    }

    private static Lock lock(RentalDeviceLockTypeEnum type) {
        return new Lock(type, null, null, TODAY, null);
    }

    private static void assertBlocked(RentalOfflineScanDecision decision, BlockReason reason, String message) {
        assertEquals(Action.BLOCKED, decision.action());
        assertEquals(reason, decision.blockReason());
        assertEquals(message, decision.message());
        assertNull(decision.upcoming());
    }

}
