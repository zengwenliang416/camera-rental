package cn.iocoder.yudao.module.rental.dal.dataobject.xianyu;

import cn.iocoder.yudao.framework.tenant.core.db.TenantBaseDO;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@TableName("xianyu_order_remark_ai_attempt")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class XianyuOrderRemarkAiAttemptDO extends TenantBaseDO {

    @TableId(type = IdType.INPUT)
    private Long xianyuOrderId;
    private String remarkSha256;
    private LocalDate referenceDate;
    private String parseVersion;
    private String model;
    private String outcome;
    private Integer consecutiveFailures;
    private LocalDateTime attemptedAt;
    private LocalDate billableStartDate;
    private LocalDate billableEndDate;
    private LocalDate shipDate;
    private LocalDate receiveDate;
    private LocalDate returnDate;
    private BigDecimal confidence;
    private String evidenceJson;

}
