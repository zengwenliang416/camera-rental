package cn.iocoder.yudao.module.rental.controller.admin.xianyu.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.LocalDate;

@Schema(description = "管理后台 - 补填闲鱼订单租期 Request VO")
@Data
public class XianyuOrderRentalPeriodUpdateReqVO {

    @NotNull
    private Long channelOrderId;

    @NotNull
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate shipDate;

    @NotNull
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate receiveDate;

    @NotNull
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate returnDate;

    @Schema(description = "打开表单时渠道订单的生效发货日，当时为空就传空")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate expectedShipDate;

    @Schema(description = "打开表单时渠道订单的生效收货日，当时为空就传空")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate expectedReceiveDate;

    @Schema(description = "打开表单时渠道订单的生效发回日，当时为空就传空")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate expectedReturnDate;

    @Schema(description = "打开表单时详情返回的 manualPeriodEntryId，当时为空就传空")
    private Long expectedManualPeriodEntryId;

}
