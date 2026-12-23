package cn.iocoder.yudao.module.rental.dal.mysql.rental;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalOfflineHandoverDO;
import cn.iocoder.yudao.module.rental.enums.rental.RentalOfflineHandoverStatusEnum;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import org.apache.ibatis.annotations.Mapper;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Mapper
public interface RentalOfflineHandoverMapper extends BaseMapperX<RentalOfflineHandoverDO> {

    default RentalOfflineHandoverDO selectOpenByDeviceId(Long deviceId) {
        return selectOne(new LambdaQueryWrapper<RentalOfflineHandoverDO>()
                .eq(RentalOfflineHandoverDO::getOpenDeviceId, deviceId));
    }

    default RentalOfflineHandoverDO selectByCheckoutRequestKey(String requestKey) {
        return selectOne(new LambdaQueryWrapper<RentalOfflineHandoverDO>()
                .eq(RentalOfflineHandoverDO::getCheckoutRequestKey, requestKey));
    }

    default RentalOfflineHandoverDO selectLatestByDeviceId(Long deviceId) {
        return selectOne(new LambdaQueryWrapper<RentalOfflineHandoverDO>()
                .eq(RentalOfflineHandoverDO::getDeviceId, deviceId)
                .orderByDesc(RentalOfflineHandoverDO::getId)
                .last("LIMIT 1"));
    }

    default RentalOfflineHandoverDO selectByIdForUpdate(Long id) {
        return selectOneForUpdate(new LambdaQueryWrapper<RentalOfflineHandoverDO>()
                .eq(RentalOfflineHandoverDO::getId, id));
    }

    default int closeIfOut(Long id, RentalOfflineHandoverStatusEnum status, String returnRequestKey,
                           Long returnUserId, LocalDateTime returnTime, String returnNote) {
        return update(new LambdaUpdateWrapper<RentalOfflineHandoverDO>()
                .eq(RentalOfflineHandoverDO::getId, id)
                .eq(RentalOfflineHandoverDO::getStatus, RentalOfflineHandoverStatusEnum.OUT.name())
                .set(RentalOfflineHandoverDO::getStatus, status.name())
                .set(RentalOfflineHandoverDO::getOpenDeviceId, null)
                .set(RentalOfflineHandoverDO::getReturnRequestKey, returnRequestKey)
                .set(RentalOfflineHandoverDO::getReturnUserId, returnUserId)
                .set(RentalOfflineHandoverDO::getReturnTime, returnTime)
                .set(RentalOfflineHandoverDO::getReturnNote, returnNote));
    }

    default int restoreIfInRepair(Long id, String restoreRequestKey, Long restoreUserId,
                                  LocalDateTime restoreTime) {
        return update(new LambdaUpdateWrapper<RentalOfflineHandoverDO>()
                .eq(RentalOfflineHandoverDO::getId, id)
                .eq(RentalOfflineHandoverDO::getStatus, RentalOfflineHandoverStatusEnum.MAINTENANCE.name())
                .isNull(RentalOfflineHandoverDO::getRestoreTime)
                .set(RentalOfflineHandoverDO::getRestoreRequestKey, restoreRequestKey)
                .set(RentalOfflineHandoverDO::getRestoreUserId, restoreUserId)
                .set(RentalOfflineHandoverDO::getRestoreTime, restoreTime));
    }

    default List<RentalOfflineHandoverDO> selectListByDeviceIdsSince(Collection<Long> deviceIds,
                                                                      LocalDateTime since) {
        if (deviceIds.isEmpty()) {
            return List.of();
        }
        return selectList(new LambdaQueryWrapper<RentalOfflineHandoverDO>()
                .in(RentalOfflineHandoverDO::getDeviceId, deviceIds)
                .ge(RentalOfflineHandoverDO::getCheckoutTime, since)
                .orderByAsc(RentalOfflineHandoverDO::getCheckoutTime)
                .orderByAsc(RentalOfflineHandoverDO::getId));
    }

}
