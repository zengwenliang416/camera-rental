package cn.iocoder.yudao.module.rental.dal.mysql.rental;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalCarryTripLineDO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import org.apache.ibatis.annotations.Mapper;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Mapper
public interface RentalCarryTripLineMapper extends BaseMapperX<RentalCarryTripLineDO> {

    default RentalCarryTripLineDO selectByTripAndDevice(Long tripId, Long deviceId) {
        return selectOne(new LambdaQueryWrapper<RentalCarryTripLineDO>()
                .eq(RentalCarryTripLineDO::getTripId, tripId)
                .eq(RentalCarryTripLineDO::getDeviceId, deviceId));
    }

    default long countActiveByTripId(Long tripId) {
        return selectCount(new LambdaQueryWrapper<RentalCarryTripLineDO>()
                .eq(RentalCarryTripLineDO::getTripId, tripId)
                .eq(RentalCarryTripLineDO::getRemoved, false));
    }

    default List<RentalCarryTripLineDO> selectActiveListByTripIds(Collection<Long> tripIds) {
        if (tripIds.isEmpty()) {
            return List.of();
        }
        return selectList(new LambdaQueryWrapper<RentalCarryTripLineDO>()
                .in(RentalCarryTripLineDO::getTripId, tripIds)
                .eq(RentalCarryTripLineDO::getRemoved, false)
                .orderByDesc(RentalCarryTripLineDO::getCreateTime)
                .orderByDesc(RentalCarryTripLineDO::getId));
    }

    default Set<Long> selectTripIdsWithActiveLines(Collection<Long> tripIds) {
        if (tripIds.isEmpty()) {
            return Set.of();
        }
        return selectObjs(new LambdaQueryWrapper<RentalCarryTripLineDO>()
                .select(RentalCarryTripLineDO::getTripId)
                .in(RentalCarryTripLineDO::getTripId, tripIds)
                .eq(RentalCarryTripLineDO::getRemoved, false)
                .groupBy(RentalCarryTripLineDO::getTripId)).stream()
                .map(tripId -> ((Number) tripId).longValue())
                .collect(Collectors.toSet());
    }

    default int updateRemoved(Long id, boolean removed) {
        return update(new LambdaUpdateWrapper<RentalCarryTripLineDO>()
                .eq(RentalCarryTripLineDO::getId, id)
                .set(RentalCarryTripLineDO::getRemoved, removed));
    }

}
