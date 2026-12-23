package cn.iocoder.yudao.module.rental.dal.mysql.rental;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalCarryTripDO;
import cn.iocoder.yudao.module.rental.enums.rental.RentalCarryTripStatusEnum;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import org.apache.ibatis.annotations.Mapper;

import java.time.LocalDateTime;

@Mapper
public interface RentalCarryTripMapper extends BaseMapperX<RentalCarryTripDO> {

    default RentalCarryTripDO selectOpenByOwner(Long ownerUserId) {
        return selectOne(new LambdaQueryWrapper<RentalCarryTripDO>()
                .eq(RentalCarryTripDO::getOpenOwnerId, ownerUserId));
    }

    default RentalCarryTripDO selectByIdForUpdate(Long id) {
        return selectOneForUpdate(new LambdaQueryWrapper<RentalCarryTripDO>()
                .eq(RentalCarryTripDO::getId, id));
    }

    default int closeIfOpen(Long id, LocalDateTime closedAt) {
        return update(new LambdaUpdateWrapper<RentalCarryTripDO>()
                .eq(RentalCarryTripDO::getId, id)
                .eq(RentalCarryTripDO::getStatus, RentalCarryTripStatusEnum.OPEN.name())
                .set(RentalCarryTripDO::getStatus, RentalCarryTripStatusEnum.CLOSED.name())
                .set(RentalCarryTripDO::getClosedAt, closedAt)
                .set(RentalCarryTripDO::getOpenOwnerId, null));
    }

    default PageResult<RentalCarryTripDO> selectPageByStartedAt(PageParam pageParam, LocalDateTime from,
                                                                LocalDateTime untilExclusive, Long ownerUserId) {
        return selectPage(pageParam, new LambdaQueryWrapper<RentalCarryTripDO>()
                .ge(RentalCarryTripDO::getStartedAt, from)
                .lt(RentalCarryTripDO::getStartedAt, untilExclusive)
                .eq(ownerUserId != null, RentalCarryTripDO::getOwnerUserId, ownerUserId)
                .orderByDesc(RentalCarryTripDO::getStartedAt)
                .orderByDesc(RentalCarryTripDO::getId));
    }

}
