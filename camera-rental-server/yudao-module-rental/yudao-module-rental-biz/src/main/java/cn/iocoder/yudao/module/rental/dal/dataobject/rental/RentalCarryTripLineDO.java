package cn.iocoder.yudao.module.rental.dal.dataobject.rental;

import cn.iocoder.yudao.framework.tenant.core.db.TenantBaseDO;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@TableName("rental_carry_trip_line")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RentalCarryTripLineDO extends TenantBaseDO {

    @TableId
    private Long id;
    private Long tripId;
    private Long deviceId;
    private Boolean removed;

}
