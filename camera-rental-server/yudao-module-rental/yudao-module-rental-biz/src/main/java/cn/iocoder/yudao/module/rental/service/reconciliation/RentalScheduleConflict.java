package cn.iocoder.yudao.module.rental.service.reconciliation;

import java.time.LocalDate;

public record RentalScheduleConflict(Long deviceId,
                                     Long rentalOrderId,
                                     LocalDate occupyStartDate,
                                     LocalDate occupyEndDateExclusive) {
}
