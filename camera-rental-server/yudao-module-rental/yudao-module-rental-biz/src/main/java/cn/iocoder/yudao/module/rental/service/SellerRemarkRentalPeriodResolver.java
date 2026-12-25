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
        if (ruleResolution.period().isSuccess() || sellerRemark == null || sellerRemark.isBlank()
                || referenceDate == null) {
            return SellerRemarkResolveResult.withoutAsking(ruleResolution);
        }
        Optional<AiModelDO> model = aiFallbackService.defaultChatModel();
        if (model.isEmpty()) {
            return SellerRemarkResolveResult.withoutAsking(ruleResolution);
        }
        SellerRemarkAiQuestion question = SellerRemarkAiQuestion.of(
                sellerRemark, referenceDate, VERSION, model.get().getModel());
        if (mode == SellerRemarkAiMode.REUSE_ANSWER && previousAttempt != null
                && previousAttempt.isSettled(question, LocalDateTime.now(clock))) {
            return SellerRemarkResolveResult.withoutAsking(
                    answerOrRule(previousAttempt.answer(), ruleResolution));
        }
        SellerRemarkAiAnswer answer = aiFallbackService.ask(sellerRemark, referenceDate, model.get());
        return SellerRemarkResolveResult.asked(answerOrRule(answer, ruleResolution),
                SellerRemarkAiAttempt.after(previousAttempt, question, answer, LocalDateTime.now(clock)));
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
