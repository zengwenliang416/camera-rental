package cn.iocoder.yudao.module.rental.integration.xianyu.service;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.rental.dal.dataobject.xianyu.XianyuOrderRemarkAiAttemptDO;
import cn.iocoder.yudao.module.rental.dal.mysql.xianyu.XianyuOrderRemarkAiAttemptMapper;
import cn.iocoder.yudao.module.rental.service.SellerRemarkAiAnswer;
import cn.iocoder.yudao.module.rental.service.SellerRemarkAiAttempt;
import cn.iocoder.yudao.module.rental.service.SellerRemarkAiQuestion;
import cn.iocoder.yudao.module.rental.service.SellerRemarkRentalPeriod;
import cn.iocoder.yudao.module.rental.service.SellerRemarkResolution;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class XianyuOrderRemarkAiAttemptService {

    private final XianyuOrderRemarkAiAttemptMapper attemptMapper;

    public XianyuOrderRemarkAiAttemptService(XianyuOrderRemarkAiAttemptMapper attemptMapper) {
        this.attemptMapper = attemptMapper;
    }

    public SellerRemarkAiAttempt find(Long xianyuOrderId) {
        XianyuOrderRemarkAiAttemptDO row = attemptMapper.selectById(xianyuOrderId);
        return row == null ? null : toAttempt(row);
    }

    public Map<Long, SellerRemarkAiAttempt> findAll(Collection<Long> xianyuOrderIds) {
        return attemptMapper.selectByIds(xianyuOrderIds).stream().collect(Collectors.toMap(
                XianyuOrderRemarkAiAttemptDO::getXianyuOrderId, XianyuOrderRemarkAiAttemptService::toAttempt));
    }

    public void save(Long xianyuOrderId, SellerRemarkAiAttempt attempt) {
        attemptMapper.upsert(TenantContextHolder.getRequiredTenantId(), toRow(xianyuOrderId, attempt));
    }

    private static SellerRemarkAiAttempt toAttempt(XianyuOrderRemarkAiAttemptDO row) {
        SellerRemarkAiQuestion question = new SellerRemarkAiQuestion(
                row.getRemarkSha256(), row.getReferenceDate(), row.getParseVersion(), row.getModel());
        return new SellerRemarkAiAttempt(question, toAnswer(row), row.getConsecutiveFailures(), row.getAttemptedAt());
    }

    private static SellerRemarkAiAnswer toAnswer(XianyuOrderRemarkAiAttemptDO row) {
        return switch (SellerRemarkAiAnswer.Outcome.valueOf(row.getOutcome())) {
            case ACCEPTED -> SellerRemarkAiAnswer.accepted(new SellerRemarkResolution(
                    SellerRemarkRentalPeriod.success(row.getParseVersion(),
                            row.getBillableStartDate(), row.getBillableEndDate(),
                            row.getShipDate(), row.getReceiveDate(), row.getReturnDate()),
                    "AI", row.getConfidence(), row.getModel(), row.getEvidenceJson()));
            case REJECTED -> SellerRemarkAiAnswer.rejected();
            case FAILED -> SellerRemarkAiAnswer.failed();
        };
    }

    private static XianyuOrderRemarkAiAttemptDO toRow(Long xianyuOrderId, SellerRemarkAiAttempt attempt) {
        SellerRemarkAiQuestion question = attempt.question();
        XianyuOrderRemarkAiAttemptDO.XianyuOrderRemarkAiAttemptDOBuilder row = XianyuOrderRemarkAiAttemptDO.builder()
                .xianyuOrderId(xianyuOrderId)
                .remarkSha256(question.remarkSha256())
                .referenceDate(question.referenceDate())
                .parseVersion(question.parseVersion())
                .model(question.model())
                .outcome(attempt.answer().outcome().name())
                .consecutiveFailures(attempt.consecutiveFailures())
                .attemptedAt(attempt.attemptedAt());
        SellerRemarkResolution accepted = attempt.answer().resolution();
        if (accepted != null) {
            SellerRemarkRentalPeriod period = accepted.period();
            row.billableStartDate(period.billableStartDate())
                    .billableEndDate(period.billableEndDate())
                    .shipDate(period.shipDate())
                    .receiveDate(period.receiveDate())
                    .returnDate(period.returnDate())
                    .confidence(accepted.confidence())
                    .evidenceJson(accepted.evidenceJson());
        }
        return row.build();
    }

}
