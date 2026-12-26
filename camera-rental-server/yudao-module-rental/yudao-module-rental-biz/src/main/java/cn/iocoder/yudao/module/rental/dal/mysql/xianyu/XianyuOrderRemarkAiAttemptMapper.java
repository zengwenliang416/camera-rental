package cn.iocoder.yudao.module.rental.dal.mysql.xianyu;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.module.rental.dal.dataobject.xianyu.XianyuOrderRemarkAiAttemptDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface XianyuOrderRemarkAiAttemptMapper extends BaseMapperX<XianyuOrderRemarkAiAttemptDO> {

    @Insert("""
            INSERT INTO xianyu_order_remark_ai_attempt (
                xianyu_order_id, tenant_id, remark_sha256, reference_date, parse_version, model, outcome,
                consecutive_failures, attempted_at, billable_start_date, billable_end_date, ship_date,
                receive_date, return_date, confidence, evidence_json,
                creator, create_time, updater, update_time, deleted
            ) VALUES (
                #{attempt.xianyuOrderId}, #{tenantId}, #{attempt.remarkSha256}, #{attempt.referenceDate},
                #{attempt.parseVersion}, #{attempt.model}, #{attempt.outcome}, #{attempt.consecutiveFailures},
                #{attempt.attemptedAt}, #{attempt.billableStartDate}, #{attempt.billableEndDate},
                #{attempt.shipDate}, #{attempt.receiveDate}, #{attempt.returnDate}, #{attempt.confidence},
                #{attempt.evidenceJson}, 'system', NOW(), 'system', NOW(), b'0'
            )
            ON DUPLICATE KEY UPDATE
                remark_sha256 = VALUES(remark_sha256),
                reference_date = VALUES(reference_date),
                parse_version = VALUES(parse_version),
                model = VALUES(model),
                outcome = VALUES(outcome),
                consecutive_failures = VALUES(consecutive_failures),
                attempted_at = VALUES(attempted_at),
                billable_start_date = VALUES(billable_start_date),
                billable_end_date = VALUES(billable_end_date),
                ship_date = VALUES(ship_date),
                receive_date = VALUES(receive_date),
                return_date = VALUES(return_date),
                confidence = VALUES(confidence),
                evidence_json = VALUES(evidence_json),
                updater = 'system',
                update_time = NOW(),
                deleted = b'0'
            """)
    void upsert(@Param("tenantId") Long tenantId, @Param("attempt") XianyuOrderRemarkAiAttemptDO attempt);

}
