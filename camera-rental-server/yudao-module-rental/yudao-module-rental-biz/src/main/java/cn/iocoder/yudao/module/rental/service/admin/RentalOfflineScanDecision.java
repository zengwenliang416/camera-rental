package cn.iocoder.yudao.module.rental.service.admin;

import java.time.LocalDate;
import java.util.List;

public record RentalOfflineScanDecision(Action action, BlockReason blockReason, String message,
                                        List<OrderPeriod> orders, OrderPeriod upcoming) {

    public enum Action {
        CHECKOUT,
        CHECKIN,
        RESTORE,
        BLOCKED
    }

    public enum BlockReason {
        ORDER_RENTED,
        ORDER_OCCUPIED,
        MAINTENANCE,
        INSPECTION_PENDING,
        MANUAL_HOLD,
        DISABLED,
        UNAVAILABLE
    }

    public record OrderPeriod(Long rentalOrderId, String orderNo, LocalDate occupyStartDate,
                              LocalDate occupyEndDateExclusive) {
    }

}
