package cn.iocoder.yudao.module.rental.service.admin;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CarryTrip;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CarryTripLine;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CarryTripSummary;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.ConcertRequest;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.Delivery;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalCarryTripDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalCarryTripLineDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalDeviceDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalOfflineHandoverDO;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalCarryTripLineMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalCarryTripMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalDeviceMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalOfflineHandoverMapper;
import cn.iocoder.yudao.module.rental.enums.rental.RentalCarryTripStatusEnum;
import cn.iocoder.yudao.module.system.api.user.AdminUserApi;
import cn.iocoder.yudao.module.system.api.user.dto.AdminUserRespDTO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.RENTAL_DEVICE_NOT_EXISTS;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.STAFF_CARRY_TRIP_INVALID;

@Service
public class RentalCarryTripService {

    static final int MAX_LINES_PER_TRIP = 500;

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    private final RentalCarryTripMapper tripMapper;
    private final RentalCarryTripLineMapper lineMapper;
    private final RentalDeviceMapper deviceMapper;
    private final RentalOfflineHandoverMapper handoverMapper;
    private final AdminUserApi adminUserApi;
    private final Clock clock;

    @Autowired
    public RentalCarryTripService(RentalCarryTripMapper tripMapper,
                                  RentalCarryTripLineMapper lineMapper,
                                  RentalDeviceMapper deviceMapper,
                                  RentalOfflineHandoverMapper handoverMapper,
                                  AdminUserApi adminUserApi) {
        this(tripMapper, lineMapper, deviceMapper, handoverMapper, adminUserApi, Clock.system(BUSINESS_ZONE));
    }

    RentalCarryTripService(RentalCarryTripMapper tripMapper,
                           RentalCarryTripLineMapper lineMapper,
                           RentalDeviceMapper deviceMapper,
                           RentalOfflineHandoverMapper handoverMapper,
                           AdminUserApi adminUserApi,
                           Clock clock) {
        this.tripMapper = tripMapper;
        this.lineMapper = lineMapper;
        this.deviceMapper = deviceMapper;
        this.handoverMapper = handoverMapper;
        this.adminUserApi = adminUserApi;
        this.clock = clock;
    }

    public CarryTrip current(Long userId) {
        RentalCarryTripDO trip = tripMapper.selectOpenByOwner(userId);
        return detail(trip != null ? trip : openTrip(userId));
    }

    @Transactional(rollbackFor = Exception.class)
    public CarryTripLine addLine(Long tripId, Long deviceId, Long userId) {
        RentalCarryTripDO trip = lockOwnOpenTrip(tripId, userId);
        if (deviceMapper.selectById(deviceId) == null) {
            throw exception(RENTAL_DEVICE_NOT_EXISTS);
        }
        RentalCarryTripLineDO line = lineMapper.selectByTripAndDevice(tripId, deviceId);
        if (line == null || Boolean.TRUE.equals(line.getRemoved())) {
            if (lineMapper.countActiveByTripId(tripId) >= MAX_LINES_PER_TRIP) {
                throw exception(STAFF_CARRY_TRIP_INVALID, "每张清单最多 " + MAX_LINES_PER_TRIP + " 台");
            }
            if (line == null) {
                line = RentalCarryTripLineDO.builder().tripId(tripId).deviceId(deviceId).removed(false).build();
                lineMapper.insert(line);
            } else {
                lineMapper.updateRemoved(line.getId(), false);
            }
        }
        return assemble(List.of(trip), List.of(line)).get(0).getLines().get(0);
    }

    @Transactional(rollbackFor = Exception.class)
    public void removeLine(Long tripId, Long deviceId, Long userId) {
        lockOwnOpenTrip(tripId, userId);
        RentalCarryTripLineDO line = lineMapper.selectByTripAndDevice(tripId, deviceId);
        if (line != null && !Boolean.TRUE.equals(line.getRemoved())) {
            lineMapper.updateRemoved(line.getId(), true);
        }
    }

    public CarryTrip close(Long tripId, Long userId) {
        RentalCarryTripDO trip = requireOwnTrip(tripMapper.selectById(tripId), userId);
        if (RentalCarryTripStatusEnum.OPEN.name().equals(trip.getStatus())) {
            tripMapper.closeIfOpen(tripId, now());
            trip = tripMapper.selectById(tripId);
        }
        return detail(trip);
    }

    @Transactional(rollbackFor = Exception.class)
    public CarryTrip setConcert(Long tripId, ConcertRequest request, Long userId) {
        RentalCarryTripDO trip = requireOwnTrip(tripMapper.selectByIdForUpdate(tripId), userId);
        LocalDate date = request.getConcertDate();
        String name = RentalConcertName.normalize(request.getConcertName());
        if (date == null && name.isEmpty()) {
            tripMapper.updateConcert(trip.getId(), null, null);
        } else if (date == null || name.isEmpty()) {
            throw exception(STAFF_CARRY_TRIP_INVALID, "演出日期和名称要一起填，或一起清除");
        } else if (RentalConcertName.length(name) > RentalConcertName.MAX_LENGTH) {
            throw exception(STAFF_CARRY_TRIP_INVALID, "演出名称最多 " + RentalConcertName.MAX_LENGTH + " 个字");
        } else {
            tripMapper.updateConcert(trip.getId(), date, name);
        }
        return detail(tripMapper.selectById(trip.getId()));
    }

    public PageResult<CarryTripSummary> page(LocalDate date, Long ownerUserId, PageParam pageParam) {
        PageResult<RentalCarryTripDO> page = tripMapper.selectPageByStartedAt(pageParam,
                date.atStartOfDay(), date.plusDays(1).atStartOfDay(), ownerUserId);
        List<RentalCarryTripDO> trips = page.getList();
        List<Long> tripIds = trips.stream().map(RentalCarryTripDO::getId).toList();
        List<CarryTripSummary> summaries = assemble(trips, lineMapper.selectActiveListByTripIds(tripIds)).stream()
                .map(trip -> BeanUtils.toBean(trip, CarryTripSummary.class))
                .toList();
        return new PageResult<>(summaries, page.getTotal());
    }

    public CarryTrip get(Long tripId) {
        RentalCarryTripDO trip = tripMapper.selectById(tripId);
        if (trip == null) {
            throw exception(STAFF_CARRY_TRIP_INVALID, "清单不存在");
        }
        return detail(trip);
    }

    private RentalCarryTripDO openTrip(Long userId) {
        RentalCarryTripDO trip = RentalCarryTripDO.builder()
                .ownerUserId(userId)
                .openOwnerId(userId)
                .status(RentalCarryTripStatusEnum.OPEN.name())
                .startedAt(now())
                .build();
        try {
            tripMapper.insert(trip);
            return trip;
        } catch (DuplicateKeyException ex) {
            RentalCarryTripDO existing = tripMapper.selectOpenByOwner(userId);
            if (existing == null) {
                throw exception(STAFF_CARRY_TRIP_INVALID, "清单状态刚发生变化，请重试");
            }
            return existing;
        }
    }

    private RentalCarryTripDO lockOwnOpenTrip(Long tripId, Long userId) {
        RentalCarryTripDO trip = requireOwnTrip(tripMapper.selectByIdForUpdate(tripId), userId);
        if (!RentalCarryTripStatusEnum.OPEN.name().equals(trip.getStatus())) {
            throw exception(STAFF_CARRY_TRIP_INVALID, "清单已结束，请开始新的一趟");
        }
        return trip;
    }

    private static RentalCarryTripDO requireOwnTrip(RentalCarryTripDO trip, Long userId) {
        if (trip == null) {
            throw exception(STAFF_CARRY_TRIP_INVALID, "清单不存在");
        }
        if (!trip.getOwnerUserId().equals(userId)) {
            throw exception(STAFF_CARRY_TRIP_INVALID, "只能操作自己的清单");
        }
        return trip;
    }

    private CarryTrip detail(RentalCarryTripDO trip) {
        return assemble(List.of(trip), lineMapper.selectActiveListByTripIds(List.of(trip.getId()))).get(0);
    }

    private List<CarryTrip> assemble(List<RentalCarryTripDO> trips, List<RentalCarryTripLineDO> lines) {
        if (trips.isEmpty()) {
            return List.of();
        }
        Set<Long> deviceIds = new HashSet<>();
        Map<Long, List<RentalCarryTripLineDO>> linesByTrip = new HashMap<>();
        for (RentalCarryTripLineDO line : lines) {
            deviceIds.add(line.getDeviceId());
            linesByTrip.computeIfAbsent(line.getTripId(), key -> new ArrayList<>()).add(line);
        }
        Map<Long, RentalDeviceDO> devices = new HashMap<>();
        if (!deviceIds.isEmpty()) {
            for (RentalDeviceDO device : deviceMapper.selectByIds(deviceIds)) {
                devices.put(device.getId(), device);
            }
        }
        LocalDateTime earliestStart = trips.stream().map(RentalCarryTripDO::getStartedAt)
                .min(LocalDateTime::compareTo).orElseThrow();
        Set<Long> userIds = new HashSet<>();
        Map<Long, List<RentalOfflineHandoverDO>> handoversByDevice = new HashMap<>();
        for (RentalOfflineHandoverDO handover : handoverMapper.selectListByDeviceIdsSince(deviceIds, earliestStart)) {
            userIds.add(handover.getCheckoutUserId());
            handoversByDevice.computeIfAbsent(handover.getDeviceId(), key -> new ArrayList<>()).add(handover);
        }
        trips.forEach(trip -> userIds.add(trip.getOwnerUserId()));
        Map<Long, AdminUserRespDTO> users = adminUserApi.getUserMap(userIds);

        List<CarryTrip> result = new ArrayList<>();
        for (RentalCarryTripDO trip : trips) {
            List<CarryTripLine> tripLines = linesByTrip.getOrDefault(trip.getId(), List.of()).stream()
                    .map(line -> toLine(trip, line, devices.get(line.getDeviceId()),
                            handoversByDevice.getOrDefault(line.getDeviceId(), List.of()), users))
                    .toList();
            CarryTrip vo = new CarryTrip();
            vo.setId(trip.getId());
            vo.setOwnerUserId(trip.getOwnerUserId());
            vo.setOwnerName(nickname(users, trip.getOwnerUserId()));
            vo.setStatus(trip.getStatus());
            vo.setStartedAt(trip.getStartedAt());
            vo.setClosedAt(trip.getClosedAt());
            vo.setDeviceCount(tripLines.size());
            vo.setDeliveredCount(count(tripLines, Delivery.DELIVERED));
            vo.setDeliveredByOtherCount(count(tripLines, Delivery.DELIVERED_BY_OTHER));
            vo.setConcertDate(trip.getConcertDate());
            vo.setConcertName(trip.getConcertName());
            vo.setLines(tripLines);
            result.add(vo);
        }
        return result;
    }

    private static CarryTripLine toLine(RentalCarryTripDO trip, RentalCarryTripLineDO line, RentalDeviceDO device,
                                        List<RentalOfflineHandoverDO> deviceHandovers,
                                        Map<Long, AdminUserRespDTO> users) {
        RentalOfflineHandoverDO byOwner = null;
        RentalOfflineHandoverDO byOther = null;
        for (RentalOfflineHandoverDO handover : deviceHandovers) {
            if (handover.getCheckoutTime().isBefore(trip.getStartedAt())
                    || (trip.getClosedAt() != null && handover.getCheckoutTime().isAfter(trip.getClosedAt()))) {
                continue;
            }
            if (trip.getOwnerUserId().equals(handover.getCheckoutUserId())) {
                byOwner = byOwner == null ? handover : byOwner;
            } else {
                byOther = byOther == null ? handover : byOther;
            }
        }
        RentalOfflineHandoverDO delivered = byOwner != null ? byOwner : byOther;

        CarryTripLine vo = new CarryTripLine();
        vo.setDeviceId(line.getDeviceId());
        if (device != null) {
            vo.setDeviceNo(device.getDeviceNo());
            vo.setEquipmentModelCode(device.getEquipmentModelCode());
            vo.setDeviceStatus(device.getStatus());
        }
        vo.setAddedAt(line.getCreateTime());
        vo.setDelivery(byOwner != null ? Delivery.DELIVERED
                : byOther != null ? Delivery.DELIVERED_BY_OTHER : Delivery.NOT_DELIVERED);
        if (delivered != null) {
            vo.setDeliveredByName(nickname(users, delivered.getCheckoutUserId()));
            vo.setDeliveredAt(delivered.getCheckoutTime());
        }
        return vo;
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
    }

    private static int count(List<CarryTripLine> lines, Delivery delivery) {
        return (int) lines.stream().filter(line -> line.getDelivery() == delivery).count();
    }

    private static String nickname(Map<Long, AdminUserRespDTO> users, Long userId) {
        AdminUserRespDTO user = users.get(userId);
        return user == null ? null : user.getNickname();
    }

}
