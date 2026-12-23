package cn.iocoder.yudao.module.rental.service.admin;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.ConcertDetail;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.ConcertDevice;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.ConcertModel;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.ConcertStaff;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.ConcertSummary;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalCarryTripDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalCarryTripLineDO;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalDeviceDO;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalCarryTripLineMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalCarryTripMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalDeviceMapper;
import cn.iocoder.yudao.module.system.api.user.AdminUserApi;
import cn.iocoder.yudao.module.system.api.user.dto.AdminUserRespDTO;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.STAFF_CARRY_TRIP_INVALID;

@Service
public class RentalCarryConcertService {

    static final String STAND_CATEGORY = "STAND";

    private static final Comparator<Show> NEWEST_FIRST = Comparator.comparing(Show::date).reversed()
            .thenComparing(Show::key);

    private final RentalCarryTripMapper tripMapper;
    private final RentalCarryTripLineMapper lineMapper;
    private final RentalDeviceMapper deviceMapper;
    private final AdminUserApi adminUserApi;

    public RentalCarryConcertService(RentalCarryTripMapper tripMapper, RentalCarryTripLineMapper lineMapper,
                                     RentalDeviceMapper deviceMapper, AdminUserApi adminUserApi) {
        this.tripMapper = tripMapper;
        this.lineMapper = lineMapper;
        this.deviceMapper = deviceMapper;
        this.adminUserApi = adminUserApi;
    }

    public PageResult<ConcertSummary> page(LocalDate date, PageParam pageParam) {
        List<Show> shows = shows(tripMapper.selectListWithConcert(date));
        List<Show> pageShows = slice(shows, pageParam);
        List<RentalCarryTripDO> pageTrips = pageShows.stream().flatMap(show -> show.trips().stream()).toList();
        Loaded loaded = load(pageTrips);
        List<ConcertSummary> summaries = pageShows.stream()
                .map(show -> BeanUtils.toBean(aggregate(show, loaded), ConcertSummary.class))
                .toList();
        return new PageResult<>(summaries, (long) shows.size());
    }

    public ConcertDetail detail(LocalDate date, String name) {
        String key = RentalConcertName.sameShowKey(name);
        Show show = shows(tripMapper.selectListWithConcert(date)).stream()
                .filter(candidate -> candidate.key().equals(key))
                .findFirst()
                .orElseThrow(() -> exception(STAFF_CARRY_TRIP_INVALID, "这一天没有这场演出的带货记录"));
        return aggregate(show, load(show.trips()));
    }

    private List<Show> shows(List<RentalCarryTripDO> trips) {
        Set<Long> withDevices = lineMapper.selectTripIdsWithActiveLines(
                trips.stream().map(RentalCarryTripDO::getId).toList());
        Map<ShowKey, List<RentalCarryTripDO>> grouped = new LinkedHashMap<>();
        for (RentalCarryTripDO trip : trips) {
            if (withDevices.contains(trip.getId())) {
                grouped.computeIfAbsent(new ShowKey(trip.getConcertDate(),
                        RentalConcertName.sameShowKey(trip.getConcertName())), key -> new ArrayList<>()).add(trip);
            }
        }
        return grouped.entrySet().stream()
                .map(entry -> new Show(entry.getKey().date(), entry.getKey().key(), entry.getValue()))
                .sorted(NEWEST_FIRST)
                .toList();
    }

    private static List<Show> slice(List<Show> shows, PageParam pageParam) {
        if (PageParam.PAGE_SIZE_NONE.equals(pageParam.getPageSize())) {
            return shows;
        }
        int from = Math.min((pageParam.getPageNo() - 1) * pageParam.getPageSize(), shows.size());
        return shows.subList(from, Math.min(from + pageParam.getPageSize(), shows.size()));
    }

    private Loaded load(List<RentalCarryTripDO> trips) {
        List<RentalCarryTripLineDO> lines = lineMapper.selectActiveListByTripIds(
                trips.stream().map(RentalCarryTripDO::getId).toList());
        Set<Long> deviceIds = lines.stream().map(RentalCarryTripLineDO::getDeviceId).collect(Collectors.toSet());
        Map<Long, RentalDeviceDO> devices = deviceIds.isEmpty() ? Map.of()
                : deviceMapper.selectByIds(deviceIds).stream()
                .collect(Collectors.toMap(RentalDeviceDO::getId, device -> device));
        Set<Long> ownerIds = trips.stream().map(RentalCarryTripDO::getOwnerUserId).collect(Collectors.toSet());
        Map<Long, List<RentalCarryTripLineDO>> linesByTrip = lines.stream()
                .collect(Collectors.groupingBy(RentalCarryTripLineDO::getTripId));
        return new Loaded(linesByTrip, devices, adminUserApi.getUserMap(ownerIds));
    }

    private static ConcertDetail aggregate(Show show, Loaded loaded) {
        Map<Long, Set<Long>> ownersByDevice = new HashMap<>();
        for (RentalCarryTripDO trip : show.trips()) {
            for (RentalCarryTripLineDO line : loaded.linesByTrip().getOrDefault(trip.getId(), List.of())) {
                ownersByDevice.computeIfAbsent(line.getDeviceId(), id -> new TreeSet<>()).add(trip.getOwnerUserId());
            }
        }

        Map<ModelKey, Integer> models = new LinkedHashMap<>();
        Map<Long, ConcertStaff> staff = new LinkedHashMap<>();
        List<ConcertDevice> devices = new ArrayList<>();
        int machines = 0;
        int stands = 0;
        for (Map.Entry<Long, Set<Long>> entry : ownersByDevice.entrySet()) {
            RentalDeviceDO device = loaded.devices().get(entry.getKey());
            boolean stand = device != null && STAND_CATEGORY.equals(device.getCategoryCode());
            String modelCode = device != null && StringUtils.hasText(device.getEquipmentModelCode())
                    ? device.getEquipmentModelCode().trim() : null;
            if (stand) {
                stands++;
            } else {
                machines++;
            }
            models.merge(new ModelKey(modelCode, stand), 1, Integer::sum);
            for (Long ownerId : entry.getValue()) {
                ConcertStaff person = staff.computeIfAbsent(ownerId, id -> newStaff(id, loaded.users()));
                if (stand) {
                    person.setStandCount(person.getStandCount() + 1);
                } else {
                    person.setMachineCount(person.getMachineCount() + 1);
                }
            }
            ConcertDevice row = new ConcertDevice();
            row.setDeviceId(entry.getKey());
            row.setDeviceNo(device == null ? null : device.getDeviceNo());
            row.setModelCode(modelCode);
            row.setStand(stand);
            row.setCarriers(entry.getValue().stream().map(id -> nickname(loaded.users(), id)).toList());
            devices.add(row);
        }

        ConcertDetail detail = new ConcertDetail();
        detail.setConcertDate(show.date());
        detail.setConcertName(show.trips().get(0).getConcertName());
        detail.setMachineCount(machines);
        detail.setStandCount(stands);
        detail.setStaffCount(staff.size());
        detail.setModels(models.entrySet().stream()
                .sorted(Comparator.comparing((Map.Entry<ModelKey, Integer> e) -> e.getKey().stand())
                        .thenComparing(e -> e.getKey().modelCode() == null)
                        .thenComparing(e -> e.getKey().modelCode() == null ? "" : e.getKey().modelCode()))
                .map(entry -> {
                    ConcertModel model = new ConcertModel();
                    model.setModelCode(entry.getKey().modelCode());
                    model.setStand(entry.getKey().stand());
                    model.setCount(entry.getValue());
                    return model;
                })
                .toList());
        detail.setStaff(staff.values().stream()
                .sorted(Comparator.comparing((ConcertStaff s) -> s.getMachineCount() + s.getStandCount()).reversed()
                        .thenComparing(ConcertStaff::getUserId))
                .toList());
        detail.setDevices(devices.stream()
                .sorted(Comparator.comparing((ConcertDevice d) -> d.getDeviceNo() == null)
                        .thenComparing(d -> d.getDeviceNo() == null ? "" : d.getDeviceNo())
                        .thenComparing(ConcertDevice::getDeviceId))
                .toList());
        return detail;
    }

    private static ConcertStaff newStaff(Long userId, Map<Long, AdminUserRespDTO> users) {
        ConcertStaff person = new ConcertStaff();
        person.setUserId(userId);
        person.setName(nickname(users, userId));
        person.setMachineCount(0);
        person.setStandCount(0);
        return person;
    }

    private static String nickname(Map<Long, AdminUserRespDTO> users, Long userId) {
        AdminUserRespDTO user = users.get(userId);
        return user == null ? null : user.getNickname();
    }

    private record ShowKey(LocalDate date, String key) {
    }

    private record Show(LocalDate date, String key, List<RentalCarryTripDO> trips) {
    }

    private record ModelKey(String modelCode, boolean stand) {
    }

    private record Loaded(Map<Long, List<RentalCarryTripLineDO>> linesByTrip, Map<Long, RentalDeviceDO> devices,
                          Map<Long, AdminUserRespDTO> users) {
    }

}
