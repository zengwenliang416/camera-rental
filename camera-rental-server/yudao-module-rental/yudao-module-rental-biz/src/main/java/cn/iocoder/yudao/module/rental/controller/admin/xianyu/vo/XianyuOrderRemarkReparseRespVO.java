package cn.iocoder.yudao.module.rental.controller.admin.xianyu.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;

@Schema(description = "管理后台 - 备注重新解析结果，三个数相加等于本次处理的订单数")
@Data
@AllArgsConstructor
public class XianyuOrderRemarkReparseRespVO {

    @Schema(description = "认出租期的订单数")
    private Integer recognizedCount;
    @Schema(description = "备注没写全的订单数")
    private Integer incompleteCount;
    @Schema(description = "AI 没给出可用答复、稍后可再试的订单数")
    private Integer aiUnavailableCount;

}
