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

@TableName("rental_offline_handover")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RentalOfflineHandoverDO extends TenantBaseDO {

    @TableId
    private Long id;
    private Long deviceId;
    private Long openDeviceId;
    private Long customerId;
    private String status;
    private LocalDate expectedReturnDate;
    private String checkoutRequestKey;
    private Long checkoutUserId;
    private LocalDateTime checkoutTime;
    private String returnRequestKey;
    private Long returnUserId;
    private LocalDateTime returnTime;
    private String returnNote;
    private String restoreRequestKey;
    private Long restoreUserId;
    private LocalDateTime restoreTime;

}
