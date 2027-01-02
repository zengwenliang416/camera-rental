package cn.iocoder.yudao.module.rental.service.reconciliation;

import cn.iocoder.yudao.module.rental.service.SellerRemarkRentalPeriod;

import java.util.Objects;

public record RentalRemarkPlanUpdate(SellerRemarkRentalPeriod previousEffectivePlan,
                                     SellerRemarkRentalPeriod candidatePlan,
                                     RentalRemarkPlanChangeType changeType,
                                     RentalPlanOrigin origin) {

    public RentalRemarkPlanUpdate {
        Objects.requireNonNull(candidatePlan, "candidatePlan");
        Objects.requireNonNull(changeType, "changeType");
        Objects.requireNonNull(origin, "origin");
    }

    public RentalRemarkPlanUpdate(SellerRemarkRentalPeriod previousEffectivePlan,
                                  SellerRemarkRentalPeriod candidatePlan,
                                  RentalRemarkPlanChangeType changeType) {
        this(previousEffectivePlan, candidatePlan, changeType, RentalPlanOrigin.REMARK);
    }

    public static RentalRemarkPlanUpdate manual(SellerRemarkRentalPeriod previousEffectivePlan,
                                                SellerRemarkRentalPeriod candidatePlan,
                                                RentalRemarkPlanChangeType changeType) {
        return new RentalRemarkPlanUpdate(previousEffectivePlan, candidatePlan, changeType, RentalPlanOrigin.MANUAL);
    }

    public boolean isManual() {
        return origin == RentalPlanOrigin.MANUAL;
    }

}
