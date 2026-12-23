package cn.iocoder.yudao.module.rental.dal.mysql.rental;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.module.rental.dal.dataobject.rental.RentalDeviceAssignmentDO;
import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

@Mapper
public interface RentalDeviceAssignmentMapper extends BaseMapperX<RentalDeviceAssignmentDO> {

    default RentalDeviceAssignmentDO selectByIdempotencyKeyForUpdate(String idempotencyKey) {
        return selectOneForUpdate(new LambdaQueryWrapper<RentalDeviceAssignmentDO>()
                .eq(RentalDeviceAssignmentDO::getIdempotencyKey, idempotencyKey));
    }

    default long countAssignedByOrderItem(Long rentalOrderItemId) {
        // Active links still occupy the order item slot until returned.
        return selectCount(new LambdaQueryWrapper<RentalDeviceAssignmentDO>()
                .eq(RentalDeviceAssignmentDO::getRentalOrderItemId, rentalOrderItemId)
                .in(RentalDeviceAssignmentDO::getStatus,
                        "ASSIGNED", "DISPATCHED", "DISPATCHED_PENDING_PLAN"));
    }

    @Select("SELECT COUNT(*) FROM rental_device_assignment"
            + " WHERE tenant_id = #{tenantId} AND device_id = #{deviceId}")
    @InterceptorIgnore(tenantLine = "true")
    long countAllByDeviceId(@Param("tenantId") Long tenantId, @Param("deviceId") Long deviceId);

    default RentalDeviceAssignmentDO selectActiveByDeviceIdForUpdate(Long deviceId) {
        return selectOneForUpdate(new LambdaQueryWrapper<RentalDeviceAssignmentDO>()
                .eq(RentalDeviceAssignmentDO::getDeviceId, deviceId)
                .in(RentalDeviceAssignmentDO::getStatus,
                        "ASSIGNED", "DISPATCHED", "DISPATCHED_PENDING_PLAN")
                .orderByDesc(RentalDeviceAssignmentDO::getId)
                .last("LIMIT 1"));
    }

    default RentalDeviceAssignmentDO selectActiveByOrderItemAndDeviceForUpdate(Long rentalOrderItemId, Long deviceId) {
        return selectOneForUpdate(new LambdaQueryWrapper<RentalDeviceAssignmentDO>()
                .eq(RentalDeviceAssignmentDO::getRentalOrderItemId, rentalOrderItemId)
                .eq(RentalDeviceAssignmentDO::getDeviceId, deviceId)
                .in(RentalDeviceAssignmentDO::getStatus,
                        "ASSIGNED", "DISPATCHED", "DISPATCHED_PENDING_PLAN")
                .orderByDesc(RentalDeviceAssignmentDO::getId)
                .last("LIMIT 1"));
    }

    default RentalDeviceAssignmentDO selectLatestByDeviceIdForUpdate(Long deviceId) {
        return selectOneForUpdate(new LambdaQueryWrapper<RentalDeviceAssignmentDO>()
                .eq(RentalDeviceAssignmentDO::getDeviceId, deviceId)
                .in(RentalDeviceAssignmentDO::getStatus, "DISPATCHED", "DISPATCHED_PENDING_PLAN", "RETURNED")
                .orderByDesc(RentalDeviceAssignmentDO::getId).last("LIMIT 1"));
    }

    default RentalDeviceAssignmentDO selectByIdForUpdate(Long id) {
        return selectOneForUpdate(new LambdaQueryWrapper<RentalDeviceAssignmentDO>()
                .eq(RentalDeviceAssignmentDO::getId, id));
    }

    default List<RentalDeviceAssignmentDO> selectActiveListByRentalOrderIds(Collection<Long> rentalOrderIds) {
        if (rentalOrderIds == null || rentalOrderIds.isEmpty()) {
            return List.of();
        }
        return selectList(new LambdaQueryWrapper<RentalDeviceAssignmentDO>()
                .in(RentalDeviceAssignmentDO::getRentalOrderId, rentalOrderIds)
                .in(RentalDeviceAssignmentDO::getStatus,
                        "ASSIGNED", "DISPATCHED", "DISPATCHED_PENDING_PLAN")
                .orderByAsc(RentalDeviceAssignmentDO::getRentalOrderId)
                .orderByAsc(RentalDeviceAssignmentDO::getId));
    }

    default List<RentalDeviceAssignmentDO> selectActiveListByRentalOrderId(Long rentalOrderId) {
        return selectList(new LambdaQueryWrapper<RentalDeviceAssignmentDO>()
                .eq(RentalDeviceAssignmentDO::getRentalOrderId, rentalOrderId)
                .in(RentalDeviceAssignmentDO::getStatus,
                        "ASSIGNED", "DISPATCHED", "DISPATCHED_PENDING_PLAN")
                .orderByAsc(RentalDeviceAssignmentDO::getId));
    }

    default List<RentalDeviceAssignmentDO> selectActiveListByDeviceId(Long deviceId) {
        return selectList(new LambdaQueryWrapper<RentalDeviceAssignmentDO>()
                .eq(RentalDeviceAssignmentDO::getDeviceId, deviceId)
                .in(RentalDeviceAssignmentDO::getStatus,
                        "ASSIGNED", "DISPATCHED", "DISPATCHED_PENDING_PLAN")
                .orderByAsc(RentalDeviceAssignmentDO::getId));
    }

    default List<RentalDeviceAssignmentDO> selectListByOrderItem(Long rentalOrderItemId) {
        return selectList(new LambdaQueryWrapper<RentalDeviceAssignmentDO>()
                .eq(RentalDeviceAssignmentDO::getRentalOrderItemId, rentalOrderItemId)
                .orderByAsc(RentalDeviceAssignmentDO::getId));
    }

}
