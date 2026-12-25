package cn.iocoder.yudao.module.rental.controller.admin.rental;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CarryTrip;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CarryTripDeviceRequest;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CarryTripLine;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CarryTripSummary;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CheckinRequest;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CheckoutRequest;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CommandResult;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.ConcertDetail;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.ConcertRequest;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.ConcertSummary;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.DeviceView;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.RestoreRequest;
import cn.iocoder.yudao.module.rental.service.admin.RentalCarryConcertService;
import cn.iocoder.yudao.module.rental.service.admin.RentalCarryTripService;
import cn.iocoder.yudao.module.rental.service.admin.RentalOfflineHandoverService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;

@RestController
@RequestMapping("/rental/staff")
@RequiredArgsConstructor
@Validated
public class RentalStaffOfflineController {

    private final RentalOfflineHandoverService handovers;
    private final RentalCarryTripService carryTrips;
    private final RentalCarryConcertService concerts;

    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @GetMapping("/offline/device")
    @PreAuthorize("@ss.hasPermission('rental:device:query')")
    public CommonResult<DeviceView> device(@RequestParam Long deviceId) {
        return success(handovers.getDeviceView(deviceId));
    }

    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @PostMapping("/offline/checkout")
    @PreAuthorize("@ss.hasPermission('rental:device:assign')")
    public CommonResult<CommandResult> checkout(@Valid @RequestBody CheckoutRequest request) {
        return success(handovers.checkout(request, getLoginUserId()));
    }

    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @PostMapping("/offline/checkin")
    @PreAuthorize("@ss.hasPermission('rental:device:assign')")
    public CommonResult<CommandResult> checkin(@Valid @RequestBody CheckinRequest request) {
        return success(handovers.checkin(request, getLoginUserId()));
    }

    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @PostMapping("/offline/restore")
    @PreAuthorize("@ss.hasPermission('rental:device:assign')")
    public CommonResult<CommandResult> restore(@Valid @RequestBody RestoreRequest request) {
        return success(handovers.restore(request, getLoginUserId()));
    }

    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @PostMapping("/carry-trips/current")
    @PreAuthorize("@ss.hasPermission('rental:device:assign')")
    public CommonResult<CarryTrip> currentCarryTrip() {
        return success(carryTrips.current(getLoginUserId()));
    }

    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @PostMapping("/carry-trips/{tripId}/lines")
    @PreAuthorize("@ss.hasPermission('rental:device:assign')")
    public CommonResult<CarryTripLine> addCarryTripLine(@PathVariable Long tripId,
                                                         @Valid @RequestBody CarryTripDeviceRequest request) {
        return success(carryTrips.addLine(tripId, request.getDeviceId(), getLoginUserId()));
    }

    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @PostMapping("/carry-trips/{tripId}/lines/remove")
    @PreAuthorize("@ss.hasPermission('rental:device:assign')")
    public CommonResult<Boolean> removeCarryTripLine(@PathVariable Long tripId,
                                                      @Valid @RequestBody CarryTripDeviceRequest request) {
        carryTrips.removeLine(tripId, request.getDeviceId(), getLoginUserId());
        return success(true);
    }

    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @PostMapping("/carry-trips/{tripId}/close")
    @PreAuthorize("@ss.hasPermission('rental:device:assign')")
    public CommonResult<CarryTrip> closeCarryTrip(@PathVariable Long tripId) {
        return success(carryTrips.close(tripId, getLoginUserId()));
    }

    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @PostMapping("/carry-trips/{tripId}/concert")
    @PreAuthorize("@ss.hasPermission('rental:device:assign')")
    public CommonResult<CarryTrip> setCarryTripConcert(@PathVariable Long tripId,
                                                       @Valid @RequestBody ConcertRequest request) {
        return success(carryTrips.setConcert(tripId, request, getLoginUserId()));
    }

    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @GetMapping("/carry-concerts")
    @PreAuthorize("@ss.hasPermission('rental:device:query')")
    public CommonResult<PageResult<ConcertSummary>> carryConcertPage(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @Valid PageParam pageParam) {
        return success(concerts.page(date, pageParam));
    }

    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @GetMapping("/carry-concerts/detail")
    @PreAuthorize("@ss.hasPermission('rental:device:query')")
    public CommonResult<ConcertDetail> carryConcertDetail(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam String name) {
        return success(concerts.detail(date, name));
    }

    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @GetMapping("/carry-trips")
    @PreAuthorize("@ss.hasPermission('rental:device:query')")
    public CommonResult<PageResult<CarryTripSummary>> carryTripPage(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Long ownerUserId,
            @Valid PageParam pageParam) {
        return success(carryTrips.page(date, ownerUserId, pageParam));
    }

    @ApiAccessLog(requestEnable = false, responseEnable = false)
    @GetMapping("/carry-trips/{tripId}")
    @PreAuthorize("@ss.hasPermission('rental:device:query')")
    public CommonResult<CarryTrip> carryTrip(@PathVariable Long tripId) {
        return success(carryTrips.get(tripId));
    }

}
