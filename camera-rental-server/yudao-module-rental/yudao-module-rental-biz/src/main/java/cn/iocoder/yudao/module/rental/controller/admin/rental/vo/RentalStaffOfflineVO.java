package cn.iocoder.yudao.module.rental.controller.admin.rental.vo;

import cn.iocoder.yudao.framework.desensitize.core.slider.annotation.MobileDesensitize;
import cn.iocoder.yudao.module.rental.service.admin.RentalOfflineScanDecision;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public class RentalStaffOfflineVO {

    private static final String REQUEST_KEY_PATTERN = "[A-Za-z0-9_-]{8,64}";
    private static final String REQUEST_KEY_MESSAGE = "请求编号格式不正确";

    public enum Outcome {
        APPLIED,
        REPLAYED,
        DONE_BY_OTHER
    }

    public enum CheckinResult {
        OK,
        PROBLEM
    }

    public enum Delivery {
        NOT_DELIVERED,
        DELIVERED,
        DELIVERED_BY_OTHER
    }

    @Data
    public static class DeviceView {
        private Long deviceId;
        private String deviceNo;
        private String equipmentModelCode;
        private String deviceStatus;
        private RentalOfflineScanDecision.Action action;
        private RentalOfflineScanDecision.BlockReason blockReason;
        private String message;
        private List<OrderPeriod> orders;
        private OrderPeriod upcoming;
        private Boolean returnDateRequired;
        private LocalDate returnDateMin;
        private LocalDate returnDateMax;
        private Handover handover;
        private Repair repair;
    }

    @Data
    public static class Repair {
        private Long handoverId;
        private String reportedByName;
        private LocalDateTime reportedAt;
        private String note;
    }

    @Data
    public static class OrderPeriod {
        private Long rentalOrderId;
        private String orderNo;
        private LocalDate occupyStartDate;
        private LocalDate occupyEndDateExclusive;
    }

    @Data
    public static class Handover {
        private Long id;
        private Long deviceId;
        private String deviceNo;
        private String status;
        private String customerName;
        @MobileDesensitize
        @ToString.Exclude
        private String customerMobile;
        private LocalDate expectedReturnDate;
        private String checkoutUserName;
        private LocalDateTime checkoutTime;
        private String returnUserName;
        private LocalDateTime returnTime;
        private String returnNote;
        private String restoreUserName;
        private LocalDateTime restoreTime;
    }

    @Data
    public static class CommandResult {
        private Outcome outcome;
        private String message;
        private String deviceStatus;
        private Handover handover;
    }

    @Data
    public static class CheckoutRequest {
        @NotNull
        private Long deviceId;
        @NotBlank
        @Pattern(regexp = REQUEST_KEY_PATTERN, message = REQUEST_KEY_MESSAGE)
        private String requestKey;
        @ToString.Exclude
        private String customerMobile;
        @ToString.Exclude
        private String customerName;
        private LocalDate expectedReturnDate;
    }

    @Data
    public static class CheckinRequest {
        @NotNull
        private Long deviceId;
        @NotNull
        private Long handoverId;
        @NotBlank
        @Pattern(regexp = REQUEST_KEY_PATTERN, message = REQUEST_KEY_MESSAGE)
        private String requestKey;
        @NotNull
        private CheckinResult result;
        @Size(max = 255)
        private String note;
    }

    @Data
    public static class RestoreRequest {
        @NotNull
        private Long deviceId;
        @NotNull
        private Long handoverId;
        @NotBlank
        @Pattern(regexp = REQUEST_KEY_PATTERN, message = REQUEST_KEY_MESSAGE)
        private String requestKey;
    }

    @Data
    public static class CarryTripDeviceRequest {
        @NotNull
        private Long deviceId;
    }

    @Data
    public static class ConcertRequest {
        private LocalDate concertDate;
        @Size(max = 200)
        private String concertName;
    }

    @Data
    public static class ConcertSummary {
        private LocalDate concertDate;
        private String concertName;
        private Integer machineCount;
        private Integer standCount;
        private Integer staffCount;
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    @ToString(callSuper = true)
    public static class ConcertDetail extends ConcertSummary {
        private List<ConcertModel> models;
        private List<ConcertStaff> staff;
        private List<ConcertDevice> devices;
    }

    @Data
    public static class ConcertModel {
        private String modelCode;
        private Boolean stand;
        private Integer count;
    }

    @Data
    public static class ConcertStaff {
        private Long userId;
        private String name;
        private Integer machineCount;
        private Integer standCount;
    }

    @Data
    public static class ConcertDevice {
        private Long deviceId;
        private String deviceNo;
        private String modelCode;
        private Boolean stand;
        private List<String> carriers;
    }

    @Data
    public static class CarryTripSummary {
        private Long id;
        private Long ownerUserId;
        private String ownerName;
        private String status;
        private LocalDateTime startedAt;
        private LocalDateTime closedAt;
        private Integer deviceCount;
        private Integer deliveredCount;
        private Integer deliveredByOtherCount;
        private LocalDate concertDate;
        private String concertName;
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    @ToString(callSuper = true)
    public static class CarryTrip extends CarryTripSummary {
        private List<CarryTripLine> lines;
    }

    @Data
    public static class CarryTripLine {
        private Long deviceId;
        private String deviceNo;
        private String equipmentModelCode;
        private String deviceStatus;
        private LocalDateTime addedAt;
        private Delivery delivery;
        private String deliveredByName;
        private LocalDateTime deliveredAt;
    }

}
