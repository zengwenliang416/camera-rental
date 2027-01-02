package cn.iocoder.yudao.module.rental.service.reconciliation;

public class RentalManualPlanRejectedException extends RuntimeException {

    private final String reasonCode;
    private final RentalScheduleConflict conflict;

    public RentalManualPlanRejectedException(String reasonCode, RentalScheduleConflict conflict) {
        super(reasonCode);
        this.reasonCode = reasonCode;
        this.conflict = conflict;
    }

    public String getReasonCode() {
        return reasonCode;
    }

    public RentalScheduleConflict getConflict() {
        return conflict;
    }

}
