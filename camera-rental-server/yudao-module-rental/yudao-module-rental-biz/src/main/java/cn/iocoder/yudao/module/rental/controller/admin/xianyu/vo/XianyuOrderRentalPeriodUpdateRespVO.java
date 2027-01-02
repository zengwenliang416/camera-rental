package cn.iocoder.yudao.module.rental.controller.admin.xianyu.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDate;

@Schema(description = "管理后台 - 补填闲鱼订单租期 Response VO")
@Data
public class XianyuOrderRentalPeriodUpdateRespVO {

    private Long channelOrderId;
    private Long rentalOrderId;
    private String preparationStatus;
    private String preparationReasonCode;
    private String rentalPeriodSource;
    private String changeType;
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate billableStartDate;
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate billableEndDate;
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate occupyStartDate;
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate occupyEndDateExclusive;
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate expectedSendBackDate;
    @Schema(description = "已发货的单把发回日改早时为 true：只改预计发回日，设备占用等回仓才放开")
    private Boolean occupancyHeldUntilReturn;

}
