package cn.iocoder.yudao.module.rental.dal.dataobject.xianyu;

import cn.iocoder.yudao.framework.tenant.core.db.TenantBaseDO;
import com.baomidou.mybatisplus.annotation.KeySequence;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@TableName("xianyu_order_rental_period_entry")
@KeySequence("xianyu_order_rental_period_entry_seq")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class XianyuOrderRentalPeriodEntryDO extends TenantBaseDO {

    @TableId
    private Long id;
    private Long xianyuOrderId;
    private Long rentalOrderId;
    private LocalDate shipDate;
    private LocalDate receiveDate;
    private LocalDate returnDate;
    private LocalDate billableStartDate;
    private LocalDate billableEndDate;
    private String changeType;
    private String sellerRemarkSha256;

}
