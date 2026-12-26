package cn.iocoder.yudao.module.rental.service;

public record SellerRemarkAiAnswer(Outcome outcome, SellerRemarkResolution resolution) {

    public enum Outcome {
        ACCEPTED,
        REJECTED,
        FAILED
    }

    public SellerRemarkAiAnswer {
        if ((outcome == Outcome.ACCEPTED) != (resolution != null)) {
            throw new IllegalArgumentException("Only an accepted AI answer carries a resolution");
        }
    }

    public static SellerRemarkAiAnswer accepted(SellerRemarkResolution resolution) {
        return new SellerRemarkAiAnswer(Outcome.ACCEPTED, resolution);
    }

    public static SellerRemarkAiAnswer rejected() {
        return new SellerRemarkAiAnswer(Outcome.REJECTED, null);
    }

    public static SellerRemarkAiAnswer failed() {
        return new SellerRemarkAiAnswer(Outcome.FAILED, null);
    }

}
