package cn.iocoder.yudao.module.rental.service.admin;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CheckinRequest;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CheckinResult;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CheckoutRequest;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CommandResult;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.DeviceView;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.Handover;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.OrderPeriod;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.Outcome;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.Repair;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.RestoreRequest;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalCustomerDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalDeviceAssignmentDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalDeviceDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalDeviceLockDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalOfflineHandoverDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalOrderDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalScheduleDO;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalCustomerMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalDeviceAssignmentMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalDeviceMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalOfflineHandoverMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalOrderMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalScheduleAllocationMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalScheduleMapper;
import cn.iocoder.yudao.module.rental.enums.rental.RentalDeviceLockTypeEnum;
import cn.iocoder.yudao.module.rental.enums.rental.RentalOfflineHandoverStatusEnum;
import cn.iocoder.yudao.module.system.api.user.AdminUserApi;
import cn.iocoder.yudao.module.system.api.user.dto.AdminUserRespDTO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.RENTAL_DEVICE_NOT_EXISTS;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.STAFF_OFFLINE_HANDOVER_REJECTED;
import static cn.iocoder.yudao.module.rental.service.admin.RentalDeviceOpsService.DEVICE_AVAILABLE;
import static cn.iocoder.yudao.module.rental.service.admin.RentalDeviceOpsService.DEVICE_MAINTENANCE;
import static cn.iocoder.yudao.module.rental.service.admin.RentalDeviceOpsService.DEVICE_RENTED;
import static cn.iocoder.yudao.module.rental.service.admin.RentalDeviceOpsService.SCHEDULE_EFFECTIVE;

@Service
public class RentalOfflineHandoverService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final Pattern MOBILE = Pattern.compile("^1[3-9]\\d{9}$");
    private static final int CUSTOMER_NAME_MAX_LENGTH = 64;

    private final RentalDeviceMapper deviceMapper;
    private final RentalOfflineHandoverMapper handoverMapper;
    private final RentalCustomerMapper customerMapper;
    private final RentalDeviceAssignmentMapper assignmentMapper;
    private final RentalScheduleMapper scheduleMapper;
    private final RentalOrderMapper orderMapper;
    private final RentalScheduleAllocationMapper allocationMapper;
    private final RentalDeviceLockService lockService;
    private final AdminUserApi adminUserApi;
    private final Clock clock;

    @Autowired
    public RentalOfflineHandoverService(RentalDeviceMapper deviceMapper,
                                        RentalOfflineHandoverMapper handoverMapper,
                                        RentalCustomerMapper customerMapper,
                                        RentalDeviceAssignmentMapper assignmentMapper,
                                        RentalScheduleMapper scheduleMapper,
                                        RentalOrderMapper orderMapper,
                                        RentalScheduleAllocationMapper allocationMapper,
                                        RentalDeviceLockService lockService,
                                        AdminUserApi adminUserApi) {
        this(deviceMapper, handoverMapper, customerMapper, assignmentMapper, scheduleMapper, orderMapper,
                allocationMapper, lockService, adminUserApi, Clock.system(BUSINESS_ZONE));
    }

    RentalOfflineHandoverService(RentalDeviceMapper deviceMapper,
                                 RentalOfflineHandoverMapper handoverMapper,
                                 RentalCustomerMapper customerMapper,
                                 RentalDeviceAssignmentMapper assignmentMapper,
                                 RentalScheduleMapper scheduleMapper,
                                 RentalOrderMapper orderMapper,
                                 RentalScheduleAllocationMapper allocationMapper,
                                 RentalDeviceLockService lockService,
                                 AdminUserApi adminUserApi,
                                 Clock clock) {
        this.deviceMapper = deviceMapper;
        this.handoverMapper = handoverMapper;
        this.customerMapper = customerMapper;
        this.assignmentMapper = assignmentMapper;
        this.scheduleMapper = scheduleMapper;
        this.orderMapper = orderMapper;
        this.allocationMapper = allocationMapper;
        this.lockService = lockService;
        this.adminUserApi = adminUserApi;
        this.clock = clock;
    }

    public DeviceView getDeviceView(Long deviceId) {
        RentalDeviceDO device = deviceMapper.selectById(deviceId);
        if (device == null) {
            throw exception(RENTAL_DEVICE_NOT_EXISTS);
        }
        RentalOfflineHandoverDO open = handoverMapper.selectOpenByDeviceId(deviceId);
        RentalOfflineHandoverDO repair = open == null ? pendingRepair(deviceId) : null;
        List<RentalDeviceLockDO> locks = allocationMapper.selectActiveLocks(
                TenantContextHolder.getRequiredTenantId(), List.of(deviceId), LocalDateTime.now(clock));
        LocalDate today = LocalDate.now(clock);
        RentalOfflineScanDecision decision = decide(device, open, repair, locks, today);

        DeviceView view = new DeviceView();
        view.setDeviceId(device.getId());
        view.setDeviceNo(device.getDeviceNo());
        view.setEquipmentModelCode(device.getEquipmentModelCode());
        view.setDeviceStatus(device.getStatus());
        view.setAction(decision.action());
        view.setBlockReason(decision.blockReason());
        view.setMessage(decision.message());
        view.setOrders(decision.orders().stream().map(RentalOfflineHandoverService::toOrderPeriod).toList());
        view.setUpcoming(decision.upcoming() == null ? null : toOrderPeriod(decision.upcoming()));
        view.setReturnDateRequired(decision.upcoming() != null);
        view.setReturnDateMin(today);
        view.setReturnDateMax(decision.upcoming() == null ? null : decision.upcoming().occupyStartDate());
        view.setHandover(decision.action() == RentalOfflineScanDecision.Action.CHECKIN
                ? toHandover(open, device) : null);
        view.setRepair(decision.action() == RentalOfflineScanDecision.Action.RESTORE ? toRepair(repair) : null);
        return view;
    }

    @Transactional(rollbackFor = Exception.class)
    public CommandResult checkout(CheckoutRequest request, Long userId) {
        String mobile = requireMobile(request.getCustomerMobile());
        String name = normalizeName(request.getCustomerName());
        RentalDeviceDO device = lockDevice(request.getDeviceId());

        RentalOfflineHandoverDO replay = handoverMapper.selectByCheckoutRequestKey(request.getRequestKey());
        if (replay != null) {
            if (!device.getId().equals(replay.getDeviceId())) {
                throw exception(STAFF_OFFLINE_HANDOVER_REJECTED, "请求编号已用于其他设备");
            }
            return result(Outcome.REPLAYED, "已经出库，无需重复提交", device, replay);
        }

        LocalDate today = LocalDate.now(clock);
        RentalOfflineHandoverDO open = handoverMapper.selectOpenByDeviceId(device.getId());
        RentalOfflineScanDecision decision = decide(device, open, open == null ? pendingRepair(device.getId()) : null,
                lockService.getActiveLocksForUpdate(device.getId()), today);
        if (decision.action() == RentalOfflineScanDecision.Action.CHECKIN) {
            return result(Outcome.DONE_BY_OTHER, "刚被别人出库", device, open);
        }
        if (decision.action() != RentalOfflineScanDecision.Action.CHECKOUT) {
            throw exception(STAFF_OFFLINE_HANDOVER_REJECTED, decision.message());
        }
        requireExpectedReturnDate(request.getExpectedReturnDate(), today, decision.upcoming());

        RentalCustomerDO customer = resolveCustomer(mobile, name);
        if (deviceMapper.updateStatusIfCurrent(device.getId(), DEVICE_AVAILABLE, DEVICE_RENTED) != 1) {
            throw exception(STAFF_OFFLINE_HANDOVER_REJECTED, "设备状态已变化，请重新扫码");
        }
        device.setStatus(DEVICE_RENTED);
        RentalOfflineHandoverDO handover = RentalOfflineHandoverDO.builder()
                .deviceId(device.getId())
                .openDeviceId(device.getId())
                .customerId(customer.getId())
                .status(RentalOfflineHandoverStatusEnum.OUT.name())
                .expectedReturnDate(request.getExpectedReturnDate())
                .checkoutRequestKey(request.getRequestKey())
                .checkoutUserId(userId)
                .checkoutTime(now())
                .build();
        try {
            handoverMapper.insert(handover);
        } catch (DuplicateKeyException ex) {
            throw exception(STAFF_OFFLINE_HANDOVER_REJECTED, "请求编号已用于其他设备");
        }
        return result(Outcome.APPLIED, "已出库", device, handover);
    }

    @Transactional(rollbackFor = Exception.class)
    public CommandResult checkin(CheckinRequest request, Long userId) {
        RentalDeviceDO device = lockDevice(request.getDeviceId());
        RentalOfflineHandoverDO handover = handoverMapper.selectByIdForUpdate(request.getHandoverId());
        if (handover == null || !device.getId().equals(handover.getDeviceId())) {
            throw exception(STAFF_OFFLINE_HANDOVER_REJECTED, "这台设备没有对应的线下出库记录，请重新扫码");
        }
        if (request.getRequestKey().equals(handover.getReturnRequestKey())) {
            return result(Outcome.REPLAYED, "已经办理过，无需重复提交", device, handover);
        }
        if (!RentalOfflineHandoverStatusEnum.OUT.name().equals(handover.getStatus())) {
            boolean returned = RentalOfflineHandoverStatusEnum.RETURNED.name().equals(handover.getStatus());
            boolean unchangedSince = returned ? isLatestOutcome(handover, device, DEVICE_AVAILABLE)
                    : handover.getRestoreTime() == null && isLatestOutcome(handover, device, DEVICE_MAINTENANCE);
            if (!unchangedSince) {
                throw exception(STAFF_OFFLINE_HANDOVER_REJECTED, "设备状态已变化，请重新扫码");
            }
            return result(Outcome.DONE_BY_OTHER, "刚被别人办理入库：" + (returned ? "已入库" : "已转维修"), device, handover);
        }

        boolean intact = request.getResult() == CheckinResult.OK;
        String deviceStatus = intact ? DEVICE_AVAILABLE : DEVICE_MAINTENANCE;
        if (deviceMapper.updateStatusIfCurrent(device.getId(), DEVICE_RENTED, deviceStatus) != 1) {
            throw exception(STAFF_OFFLINE_HANDOVER_REJECTED, "设备状态已变化，请重新扫码");
        }
        device.setStatus(deviceStatus);
        int closed;
        try {
            closed = handoverMapper.closeIfOut(handover.getId(),
                    intact ? RentalOfflineHandoverStatusEnum.RETURNED : RentalOfflineHandoverStatusEnum.MAINTENANCE,
                    request.getRequestKey(), userId, now(), trimToNull(request.getNote()));
        } catch (DuplicateKeyException ex) {
            throw exception(STAFF_OFFLINE_HANDOVER_REJECTED, "请求编号已用于其他入库");
        }
        if (closed != 1) {
            throw exception(STAFF_OFFLINE_HANDOVER_REJECTED, "出库记录已变化，请重新扫码");
        }
        return result(Outcome.APPLIED, intact ? "已入库，可再租" : "已转维修", device,
                handoverMapper.selectById(handover.getId()));
    }

    @Transactional(rollbackFor = Exception.class)
    public CommandResult restore(RestoreRequest request, Long userId) {
        RentalDeviceDO device = lockDevice(request.getDeviceId());
        RentalOfflineHandoverDO handover = handoverMapper.selectByIdForUpdate(request.getHandoverId());
        if (handover == null || !device.getId().equals(handover.getDeviceId())
                || !RentalOfflineHandoverStatusEnum.MAINTENANCE.name().equals(handover.getStatus())) {
            throw exception(STAFF_OFFLINE_HANDOVER_REJECTED, "这台设备没有对应的线下转维修记录，请重新扫码");
        }
        if (request.getRequestKey().equals(handover.getRestoreRequestKey())) {
            return result(Outcome.REPLAYED, "已经恢复，无需重复提交", device, handover);
        }
        if (handover.getRestoreTime() != null) {
            if (!isLatestOutcome(handover, device, DEVICE_AVAILABLE)) {
                throw exception(STAFF_OFFLINE_HANDOVER_REJECTED, "设备状态已变化，请重新扫码");
            }
            return result(Outcome.DONE_BY_OTHER, "已经恢复，刚被别人恢复可租", device, handover);
        }

        RentalOfflineHandoverDO pending = pendingRepair(device.getId());
        RentalOfflineScanDecision decision = decide(device, handoverMapper.selectOpenByDeviceId(device.getId()),
                pending, lockService.getActiveLocksForUpdate(device.getId()), LocalDate.now(clock));
        if (decision.action() != RentalOfflineScanDecision.Action.RESTORE) {
            throw exception(STAFF_OFFLINE_HANDOVER_REJECTED, decision.message());
        }
        if (!handover.getId().equals(pending.getId())) {
            throw exception(STAFF_OFFLINE_HANDOVER_REJECTED, "维修记录已变化，请重新扫码");
        }
        if (deviceMapper.updateStatusIfCurrent(device.getId(), DEVICE_MAINTENANCE, DEVICE_AVAILABLE) != 1) {
            throw exception(STAFF_OFFLINE_HANDOVER_REJECTED, "设备状态已变化，请重新扫码");
        }
        device.setStatus(DEVICE_AVAILABLE);
        int restored;
        try {
            restored = handoverMapper.restoreIfInRepair(handover.getId(), request.getRequestKey(), userId, now());
        } catch (DuplicateKeyException ex) {
            throw exception(STAFF_OFFLINE_HANDOVER_REJECTED, "请求编号已用于其他恢复");
        }
        if (restored != 1) {
            throw exception(STAFF_OFFLINE_HANDOVER_REJECTED, "维修记录已变化，请重新扫码");
        }
        return result(Outcome.APPLIED, "已恢复可租", device, handoverMapper.selectById(handover.getId()));
    }

    private boolean isLatestOutcome(RentalOfflineHandoverDO handover, RentalDeviceDO device, String deviceStatus) {
        RentalOfflineHandoverDO latest = handoverMapper.selectLatestByDeviceId(device.getId());
        return deviceStatus.equals(device.getStatus()) && handover.getId().equals(latest.getId());
    }

    private RentalOfflineHandoverDO pendingRepair(Long deviceId) {
        RentalOfflineHandoverDO latest = handoverMapper.selectLatestByDeviceId(deviceId);
        boolean inRepair = latest != null && latest.getRestoreTime() == null
                && RentalOfflineHandoverStatusEnum.MAINTENANCE.name().equals(latest.getStatus());
        return inRepair ? latest : null;
    }

    private RentalDeviceDO lockDevice(Long deviceId) {
        RentalDeviceDO device = deviceMapper.selectByIdForUpdate(deviceId);
        if (device == null) {
            throw exception(RENTAL_DEVICE_NOT_EXISTS);
        }
        return device;
    }

    private RentalOfflineScanDecision decide(RentalDeviceDO device, RentalOfflineHandoverDO open,
                                             RentalOfflineHandoverDO pendingRepair,
                                             List<RentalDeviceLockDO> locks, LocalDate today) {
        List<RentalDeviceAssignmentDO> assignments = assignmentMapper.selectActiveListByDeviceId(device.getId());
        Map<Long, RentalScheduleDO> schedules = effectiveSchedulesById(assignments);
        Map<Long, String> orderNos = orderNosById(assignments, locks);
        return RentalOfflineScanPolicy.decide(new RentalOfflineScanPolicy.Facts(
                Boolean.TRUE.equals(device.getEnabled()),
                device.getStatus(),
                open != null,
                pendingRepair != null,
                assignments.stream().map(assignment -> {
                    RentalScheduleDO schedule = schedules.get(assignment.getScheduleId());
                    return new RentalOfflineScanPolicy.Assignment(
                            assignment.getRentalOrderId(),
                            orderNos.get(assignment.getRentalOrderId()),
                            assignment.getStatus(),
                            schedule == null ? null : schedule.getOccupyStartDate(),
                            schedule == null ? null : schedule.getOccupyEndDateExclusive());
                }).toList(),
                locks.stream().map(lock -> new RentalOfflineScanPolicy.Lock(
                        RentalDeviceLockTypeEnum.valueOf(lock.getLockType()),
                        lock.getRentalOrderId(),
                        orderNos.get(lock.getRentalOrderId()),
                        lock.getStartTime().toLocalDate(),
                        lock.getPlannedEndTime() == null ? null : lock.getPlannedEndTime().toLocalDate())).toList(),
                today));
    }

    private Map<Long, RentalScheduleDO> effectiveSchedulesById(List<RentalDeviceAssignmentDO> assignments) {
        Set<Long> scheduleIds = new HashSet<>();
        for (RentalDeviceAssignmentDO assignment : assignments) {
            if (assignment.getScheduleId() != null) {
                scheduleIds.add(assignment.getScheduleId());
            }
        }
        Map<Long, RentalScheduleDO> schedules = new HashMap<>();
        if (scheduleIds.isEmpty()) {
            return schedules;
        }
        for (RentalScheduleDO schedule : scheduleMapper.selectByIds(scheduleIds)) {
            if (SCHEDULE_EFFECTIVE.equals(schedule.getStatus())) {
                schedules.put(schedule.getId(), schedule);
            }
        }
        return schedules;
    }

    private Map<Long, String> orderNosById(List<RentalDeviceAssignmentDO> assignments,
                                           List<RentalDeviceLockDO> locks) {
        Set<Long> orderIds = new HashSet<>();
        for (RentalDeviceAssignmentDO assignment : assignments) {
            if (assignment.getRentalOrderId() != null) {
                orderIds.add(assignment.getRentalOrderId());
            }
        }
        for (RentalDeviceLockDO lock : locks) {
            if (lock.getRentalOrderId() != null) {
                orderIds.add(lock.getRentalOrderId());
            }
        }
        Map<Long, String> orderNos = new HashMap<>();
        if (orderIds.isEmpty()) {
            return orderNos;
        }
        for (RentalOrderDO order : orderMapper.selectByIds(orderIds)) {
            orderNos.put(order.getId(), order.getOrderNo());
        }
        return orderNos;
    }

    private RentalCustomerDO resolveCustomer(String mobile, String name) {
        RentalCustomerDO existing = customerMapper.selectByMobile(mobile);
        if (existing == null) {
            RentalCustomerDO customer = RentalCustomerDO.builder()
                    .name(name == null ? "" : name)
                    .mobile(mobile)
                    .build();
            customerMapper.insert(customer);
            return customer;
        }
        if (name != null && !name.equals(existing.getName())) {
            customerMapper.updateById(RentalCustomerDO.builder().id(existing.getId()).name(name).build());
            existing.setName(name);
        }
        return existing;
    }

    private CommandResult result(Outcome outcome, String message, RentalDeviceDO device,
                                 RentalOfflineHandoverDO handover) {
        CommandResult result = new CommandResult();
        result.setOutcome(outcome);
        result.setMessage(message);
        result.setDeviceStatus(device.getStatus());
        result.setHandover(toHandover(handover, device));
        return result;
    }

    private Handover toHandover(RentalOfflineHandoverDO handover, RentalDeviceDO device) {
        RentalCustomerDO customer = customerMapper.selectById(handover.getCustomerId());
        Set<Long> userIds = new HashSet<>();
        userIds.add(handover.getCheckoutUserId());
        if (handover.getReturnUserId() != null) {
            userIds.add(handover.getReturnUserId());
        }
        if (handover.getRestoreUserId() != null) {
            userIds.add(handover.getRestoreUserId());
        }
        Map<Long, AdminUserRespDTO> users = adminUserApi.getUserMap(userIds);

        Handover vo = new Handover();
        vo.setId(handover.getId());
        vo.setDeviceId(device.getId());
        vo.setDeviceNo(device.getDeviceNo());
        vo.setStatus(handover.getStatus());
        vo.setCustomerName(trimToNull(customer.getName()));
        vo.setCustomerMobile(customer.getMobile());
        vo.setExpectedReturnDate(handover.getExpectedReturnDate());
        vo.setCheckoutUserName(nickname(users, handover.getCheckoutUserId()));
        vo.setCheckoutTime(handover.getCheckoutTime());
        vo.setReturnUserName(nickname(users, handover.getReturnUserId()));
        vo.setReturnTime(handover.getReturnTime());
        vo.setReturnNote(handover.getReturnNote());
        vo.setRestoreUserName(nickname(users, handover.getRestoreUserId()));
        vo.setRestoreTime(handover.getRestoreTime());
        return vo;
    }

    private Repair toRepair(RentalOfflineHandoverDO handover) {
        Map<Long, AdminUserRespDTO> users = adminUserApi.getUserMap(Set.of(handover.getReturnUserId()));
        Repair vo = new Repair();
        vo.setHandoverId(handover.getId());
        vo.setReportedByName(nickname(users, handover.getReturnUserId()));
        vo.setReportedAt(handover.getReturnTime());
        vo.setNote(handover.getReturnNote());
        return vo;
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
    }

    private static void requireExpectedReturnDate(LocalDate expectedReturnDate, LocalDate today,
                                                  RentalOfflineScanDecision.OrderPeriod upcoming) {
        if (expectedReturnDate == null) {
            if (upcoming != null) {
                throw exception(STAFF_OFFLINE_HANDOVER_REJECTED, "订单 " + RentalOfflineScanPolicy.orderLabel(upcoming)
                        + " 将于 " + upcoming.occupyStartDate() + " 开始占用，必须填写预计归还日期");
            }
            return;
        }
        if (expectedReturnDate.isBefore(today)) {
            throw exception(STAFF_OFFLINE_HANDOVER_REJECTED, "预计归还日期不能早于今天");
        }
        if (upcoming != null && expectedReturnDate.isAfter(upcoming.occupyStartDate())) {
            throw exception(STAFF_OFFLINE_HANDOVER_REJECTED, "预计归还日期不能晚于订单 "
                    + RentalOfflineScanPolicy.orderLabel(upcoming) + " 的排期开始日 " + upcoming.occupyStartDate());
        }
    }

    private static String requireMobile(String value) {
        String mobile = value == null ? "" : value.trim();
        if (!MOBILE.matcher(mobile).matches()) {
            throw exception(STAFF_OFFLINE_HANDOVER_REJECTED, "客户电话格式不正确");
        }
        return mobile;
    }

    private static String normalizeName(String value) {
        String name = trimToNull(value);
        if (name != null && name.length() > CUSTOMER_NAME_MAX_LENGTH) {
            throw exception(STAFF_OFFLINE_HANDOVER_REJECTED, "客户姓名最多 " + CUSTOMER_NAME_MAX_LENGTH + " 个字");
        }
        return name;
    }

    private static OrderPeriod toOrderPeriod(RentalOfflineScanDecision.OrderPeriod period) {
        OrderPeriod vo = new OrderPeriod();
        vo.setRentalOrderId(period.rentalOrderId());
        vo.setOrderNo(period.orderNo());
        vo.setOccupyStartDate(period.occupyStartDate());
        vo.setOccupyEndDateExclusive(period.occupyEndDateExclusive());
        return vo;
    }

    private static String nickname(Map<Long, AdminUserRespDTO> users, Long userId) {
        AdminUserRespDTO user = userId == null ? null : users.get(userId);
        return user == null ? null : user.getNickname();
    }

    private static String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

}
