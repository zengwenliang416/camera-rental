package cn.iocoder.yudao.module.rental.service;

import cn.iocoder.yudao.module.ai.dal.dataobject.model.AiModelDO;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

@Service
public class SellerRemarkRentalPeriodResolver {

    public static final String VERSION = "SELLER_REMARK_V7_AI";

    private final SellerRemarkRentalPeriodParser ruleParser;
    private final SellerRemarkAiFallbackService aiFallbackService;

    public SellerRemarkRentalPeriodResolver(SellerRemarkRentalPeriodParser ruleParser,
                                            SellerRemarkAiFallbackService aiFallbackService) {
        this.ruleParser = ruleParser;
        this.aiFallbackService = aiFallbackService;
    }

    public SellerRemarkResolveResult resolve(String sellerRemark, LocalDate referenceDate,
                                             SellerRemarkAiAttempt previousAttempt, SellerRemarkAiMode mode,
                                             Clock clock) {
        SellerRemarkResolution ruleResolution = SellerRemarkResolution.rule(withCurrentVersion(
                ruleParser.parse(sellerRemark, referenceDate)));
        if (ruleResolution.period().isSuccess() || !hasRemarkToAsk(sellerRemark) || referenceDate == null) {
            return SellerRemarkResolveResult.withoutAsking(ruleResolution);
        }
        Optional<AiModelDO> model = aiFallbackService.defaultChatModel();
        if (model.isEmpty()) {
            return SellerRemarkResolveResult.aiUnavailable(ruleResolution);
        }
        SellerRemarkAiQuestion question = SellerRemarkAiQuestion.of(
                sellerRemark, referenceDate, VERSION, model.get().getModel());
        SellerRemarkAiAttempt lastAttemptForThisQuestion = previousAttempt != null
                && previousAttempt.question().equals(question) ? previousAttempt : null;
        boolean reuseAnswer = mode == SellerRemarkAiMode.REUSE_ANSWER && lastAttemptForThisQuestion != null
                && lastAttemptForThisQuestion.isSettled(question, LocalDateTime.now(clock));
        if (reuseAnswer) {
            SellerRemarkAiAnswer lastAnswer = lastAttemptForThisQuestion.answer();
            return SellerRemarkResolveResult.reusing(answerOrRule(lastAnswer, ruleResolution), lastAnswer);
        }
        if (aiFallbackService.isPaused()) {
            return SellerRemarkResolveResult.aiUnavailable(lastAttemptForThisQuestion == null ? ruleResolution
                    : answerOrRule(lastAttemptForThisQuestion.answer(), ruleResolution));
        }
        SellerRemarkAiAnswer answer = aiFallbackService.ask(sellerRemark, referenceDate, model.get());
        return SellerRemarkResolveResult.asked(answerOrRule(answer, ruleResolution),
                SellerRemarkAiAttempt.after(previousAttempt, question, answer, LocalDateTime.now(clock)));
    }

    public static boolean awaitsAiAnswer(String sellerRemark, SellerRemarkAiAttempt lastAttempt, LocalDateTime now) {
        if (!hasRemarkToAsk(sellerRemark)) {
            return false;
        }
        if (lastAttempt == null) {
            return true;
        }
        SellerRemarkAiQuestion asked = lastAttempt.question();
        boolean sameRemark = SellerRemarkAiQuestion.of(sellerRemark, asked.referenceDate(), VERSION, asked.model())
                .equals(asked);
        return !sameRemark || !lastAttempt.isSettled(asked, now);
    }

    private static boolean hasRemarkToAsk(String sellerRemark) {
        return sellerRemark != null && !sellerRemark.isBlank();
    }

    private static SellerRemarkResolution answerOrRule(SellerRemarkAiAnswer answer,
                                                       SellerRemarkResolution ruleResolution) {
        return answer.outcome() == SellerRemarkAiAnswer.Outcome.ACCEPTED ? answer.resolution() : ruleResolution;
    }

    private SellerRemarkRentalPeriod withCurrentVersion(SellerRemarkRentalPeriod value) {
        return new SellerRemarkRentalPeriod(VERSION, value.status(),
                value.billableStartDate(), value.billableEndDate(),
                value.shipDate(), value.receiveDate(), value.returnDate(),
                value.reasonCode());
    }

}
