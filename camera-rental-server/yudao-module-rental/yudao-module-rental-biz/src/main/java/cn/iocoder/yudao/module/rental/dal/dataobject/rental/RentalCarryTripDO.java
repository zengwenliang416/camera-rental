package cn.iocoder.yudao.module.rental.dal.dataobject.rental;

import cn.iocoder.yudao.framework.tenant.core.db.TenantBaseDO;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

@TableName("rental_carry_trip")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RentalCarryTripDO extends TenantBaseDO {

    @TableId
    private Long id;
    private Long ownerUserId;
    private Long openOwnerId;
    private String status;
    private LocalDateTime startedAt;
    private LocalDateTime closedAt;
    private LocalDate concertDate;
    private String concertName;

}
