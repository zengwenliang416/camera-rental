package cn.iocoder.yudao.module.rental.service.admin;

import cn.iocoder.yudao.module.rental.enums.rental.RentalDeviceLockTypeEnum;
import cn.iocoder.yudao.module.rental.service.admin.RentalOfflineScanDecision.Action;
import cn.iocoder.yudao.module.rental.service.admin.RentalOfflineScanDecision.BlockReason;
import cn.iocoder.yudao.module.rental.service.admin.RentalOfflineScanDecision.OrderPeriod;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

import static cn.iocoder.yudao.module.rental.service.admin.RentalDeviceOpsService.ASSIGN_ASSIGNED;
import static cn.iocoder.yudao.module.rental.service.admin.RentalDeviceOpsService.ASSIGN_DISPATCHED;
import static cn.iocoder.yudao.module.rental.service.admin.RentalDeviceOpsService.ASSIGN_DISPATCHED_PENDING_PLAN;
import static cn.iocoder.yudao.module.rental.service.admin.RentalDeviceOpsService.DEVICE_AVAILABLE;
import static cn.iocoder.yudao.module.rental.service.admin.RentalDeviceOpsService.DEVICE_MAINTENANCE;

public final class RentalOfflineScanPolicy {

    public record Assignment(Long rentalOrderId, String orderNo, String status,
                             LocalDate occupyStartDate, LocalDate occupyEndDateExclusive) {
    }

    public record Lock(RentalDeviceLockTypeEnum type, Long rentalOrderId, String orderNo,
                       LocalDate startDate, LocalDate plannedEndDate) {
    }

    public record Facts(boolean enabled, String deviceStatus, boolean checkedOutOffline,
                        boolean offlineRepairPending, List<Assignment> assignments, List<Lock> locks,
                        LocalDate today) {
    }

    private RentalOfflineScanPolicy() {
    }

    public static RentalOfflineScanDecision decide(Facts facts) {
        if (facts.checkedOutOffline()) {
            return new RentalOfflineScanDecision(Action.CHECKIN, null, "已线下出库，可办理入库", List.of(), null);
        }
        if (!facts.enabled()) {
            return blocked(BlockReason.DISABLED, "设备已停用", List.of());
        }
        if (facts.offlineRepairPending() && DEVICE_MAINTENANCE.equals(facts.deviceStatus())
                && facts.locks().isEmpty()) {
            return new RentalOfflineScanDecision(Action.RESTORE, null,
                    "维修中：线下入库时报了问题，修好后可恢复可租", List.of(), null);
        }
        List<Assignment> dispatched = facts.assignments().stream()
                .filter(assignment -> ASSIGN_DISPATCHED.equals(assignment.status())
                        || ASSIGN_DISPATCHED_PENDING_PLAN.equals(assignment.status()))
                .toList();
        if (!dispatched.isEmpty()) {
            List<OrderPeriod> rented = dispatched.stream().map(RentalOfflineScanPolicy::period).toList();
            return blocked(BlockReason.ORDER_RENTED,
                    "这是订单 " + join(rented, RentalOfflineScanPolicy::orderLabel) + " 的设备，请走订单回仓", rented);
        }
        List<Assignment> assigned = facts.assignments().stream()
                .filter(assignment -> ASSIGN_ASSIGNED.equals(assignment.status()))
                .toList();
        List<OrderPeriod> occupied = new ArrayList<>();
        assigned.stream()
                .filter(assignment -> assignment.occupyStartDate() == null
                        || !assignment.occupyStartDate().isAfter(facts.today()))
                .map(RentalOfflineScanPolicy::period)
                .forEach(occupied::add);
        facts.locks().stream()
                .filter(lock -> lock.type() == RentalDeviceLockTypeEnum.ORDER_HOLD)
                .map(lock -> new OrderPeriod(lock.rentalOrderId(), lock.orderNo(), lock.startDate(),
                        lock.plannedEndDate() == null ? null : lock.plannedEndDate().plusDays(1)))
                .forEach(occupied::add);
        if (!occupied.isEmpty()) {
            return blocked(BlockReason.ORDER_OCCUPIED,
                    "设备已被订单 " + join(occupied, order -> orderLabel(order) + "（" + periodLabel(order) + "）")
                            + "占用，不能线下出库",
                    List.copyOf(occupied));
        }
        if (DEVICE_MAINTENANCE.equals(facts.deviceStatus()) || locked(facts, RentalDeviceLockTypeEnum.MAINTENANCE)) {
            return blocked(BlockReason.MAINTENANCE, "维修中，请走原有复检，不能线下办理", List.of());
        }
        if (locked(facts, RentalDeviceLockTypeEnum.RETURN_INSPECTION)) {
            return blocked(BlockReason.INSPECTION_PENDING, "待检测，不能出库", List.of());
        }
        if (locked(facts, RentalDeviceLockTypeEnum.MANUAL_HOLD)) {
            return blocked(BlockReason.MANUAL_HOLD, "人工锁定中，不能出库", List.of());
        }
        if (!DEVICE_AVAILABLE.equals(facts.deviceStatus())) {
            return blocked(BlockReason.UNAVAILABLE, "设备状态为 " + facts.deviceStatus() + "，不能线下出库", List.of());
        }
        OrderPeriod upcoming = assigned.stream()
                .min(Comparator.comparing(Assignment::occupyStartDate))
                .map(RentalOfflineScanPolicy::period)
                .orElse(null);
        String message = upcoming == null ? "在库，可线下出库"
                : "在库，可线下出库；订单 " + orderLabel(upcoming) + " 将于 " + upcoming.occupyStartDate()
                + " 开始占用，最晚当天归还";
        return new RentalOfflineScanDecision(Action.CHECKOUT, null, message, List.of(), upcoming);
    }

    static String periodLabel(OrderPeriod period) {
        if (period.occupyStartDate() == null || period.occupyEndDateExclusive() == null) {
            return "时间待定";
        }
        return period.occupyStartDate() + "～" + period.occupyEndDateExclusive().minusDays(1);
    }

    static String orderLabel(OrderPeriod period) {
        return period.orderNo() != null ? period.orderNo() : "#" + period.rentalOrderId();
    }

    private static String join(List<OrderPeriod> periods, Function<OrderPeriod, String> label) {
        return periods.stream().map(label).distinct().collect(Collectors.joining("、"));
    }

    private static RentalOfflineScanDecision blocked(BlockReason reason, String message, List<OrderPeriod> orders) {
        return new RentalOfflineScanDecision(Action.BLOCKED, reason, message, orders, null);
    }

    private static OrderPeriod period(Assignment assignment) {
        return new OrderPeriod(assignment.rentalOrderId(), assignment.orderNo(),
                assignment.occupyStartDate(), assignment.occupyEndDateExclusive());
    }

    private static boolean locked(Facts facts, RentalDeviceLockTypeEnum type) {
        return facts.locks().stream().anyMatch(lock -> lock.type() == type);
    }

}
