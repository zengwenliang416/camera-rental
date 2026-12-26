package cn.iocoder.yudao.module.rental.service;

import java.time.Duration;
import java.time.LocalDateTime;

public record SellerRemarkAiAttempt(SellerRemarkAiQuestion question, SellerRemarkAiAnswer answer,
                                    int consecutiveFailures, LocalDateTime attemptedAt) {

    private static final Duration FIRST_RETRY_DELAY = Duration.ofMinutes(10);
    private static final Duration MAX_RETRY_DELAY = Duration.ofHours(24);

    public SellerRemarkAiAttempt {
        if ((answer.outcome() == SellerRemarkAiAnswer.Outcome.FAILED) != (consecutiveFailures > 0)) {
            throw new IllegalArgumentException("Only a failed AI call counts consecutive failures");
        }
    }

    static SellerRemarkAiAttempt after(SellerRemarkAiAttempt previous, SellerRemarkAiQuestion question,
                                       SellerRemarkAiAnswer answer, LocalDateTime attemptedAt) {
        if (answer.outcome() != SellerRemarkAiAnswer.Outcome.FAILED) {
            return new SellerRemarkAiAttempt(question, answer, 0, attemptedAt);
        }
        int failuresSoFar = previous != null && previous.question().equals(question)
                ? previous.consecutiveFailures() : 0;
        return new SellerRemarkAiAttempt(question, answer, failuresSoFar + 1, attemptedAt);
    }

    boolean isSettled(SellerRemarkAiQuestion asked, LocalDateTime now) {
        if (!question.equals(asked)) {
            return false;
        }
        return answer.outcome() != SellerRemarkAiAnswer.Outcome.FAILED || now.isBefore(retryAt());
    }

    private LocalDateTime retryAt() {
        Duration delay = FIRST_RETRY_DELAY;
        for (int failure = 1; failure < consecutiveFailures && delay.compareTo(MAX_RETRY_DELAY) < 0; failure++) {
            delay = delay.multipliedBy(2);
        }
        return attemptedAt.plus(delay.compareTo(MAX_RETRY_DELAY) > 0 ? MAX_RETRY_DELAY : delay);
    }

}
