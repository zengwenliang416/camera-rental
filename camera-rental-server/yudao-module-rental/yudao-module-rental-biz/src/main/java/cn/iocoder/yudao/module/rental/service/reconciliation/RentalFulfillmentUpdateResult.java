package cn.iocoder.yudao.module.rental.service.reconciliation;

public record RentalFulfillmentUpdateResult(boolean planApplied,
                                            boolean modelApplied,
                                            boolean reviewRequired,
                                            String reasonCode,
                                            RentalScheduleConflict conflict) {

    public static RentalFulfillmentUpdateResult applied(boolean planApplied, boolean modelApplied) {
        return new RentalFulfillmentUpdateResult(planApplied, modelApplied, false, null, null);
    }

    public static RentalFulfillmentUpdateResult review(String reasonCode) {
        return new RentalFulfillmentUpdateResult(false, false, true, reasonCode, null);
    }

    public static RentalFulfillmentUpdateResult conflict(String reasonCode, RentalScheduleConflict conflict) {
        return new RentalFulfillmentUpdateResult(false, false, true, reasonCode, conflict);
    }

}
