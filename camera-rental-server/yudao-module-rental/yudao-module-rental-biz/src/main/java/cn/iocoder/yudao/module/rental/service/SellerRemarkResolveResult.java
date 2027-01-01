package cn.iocoder.yudao.module.rental.service;

import java.util.Optional;

public record SellerRemarkResolveResult(SellerRemarkResolution resolution,
                                        Optional<SellerRemarkAiAttempt> newAttempt,
                                        SellerRemarkOutcome outcome) {

    static SellerRemarkResolveResult withoutAsking(SellerRemarkResolution resolution) {
        return new SellerRemarkResolveResult(resolution, Optional.empty(),
                recognizedOr(SellerRemarkOutcome.INCOMPLETE, resolution));
    }

    static SellerRemarkResolveResult reusing(SellerRemarkResolution resolution, SellerRemarkAiAnswer answer) {
        return new SellerRemarkResolveResult(resolution, Optional.empty(),
                recognizedOr(unrecognizedOutcome(answer), resolution));
    }

    static SellerRemarkResolveResult aiUnavailable(SellerRemarkResolution resolution) {
        return new SellerRemarkResolveResult(resolution, Optional.empty(),
                recognizedOr(SellerRemarkOutcome.AI_UNAVAILABLE, resolution));
    }

    static SellerRemarkResolveResult asked(SellerRemarkResolution resolution, SellerRemarkAiAttempt attempt) {
        return new SellerRemarkResolveResult(resolution, Optional.of(attempt),
                recognizedOr(unrecognizedOutcome(attempt.answer()), resolution));
    }

    private static SellerRemarkOutcome recognizedOr(SellerRemarkOutcome otherwise,
                                                    SellerRemarkResolution resolution) {
        return resolution.period().isSuccess() ? SellerRemarkOutcome.RECOGNIZED : otherwise;
    }

    private static SellerRemarkOutcome unrecognizedOutcome(SellerRemarkAiAnswer answer) {
        return answer.outcome() == SellerRemarkAiAnswer.Outcome.FAILED
                ? SellerRemarkOutcome.AI_UNAVAILABLE : SellerRemarkOutcome.INCOMPLETE;
    }

}
