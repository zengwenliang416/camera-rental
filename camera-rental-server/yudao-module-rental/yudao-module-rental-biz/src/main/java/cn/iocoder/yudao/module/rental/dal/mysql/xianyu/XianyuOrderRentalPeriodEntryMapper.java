package cn.iocoder.yudao.module.rental.dal.mysql.xianyu;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.module.rental.dal.dataobject.xianyu.XianyuOrderRentalPeriodEntryDO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.apache.ibatis.annotations.Mapper;

import java.util.Collection;
import java.util.List;

@Mapper
public interface XianyuOrderRentalPeriodEntryMapper extends BaseMapperX<XianyuOrderRentalPeriodEntryDO> {

    default XianyuOrderRentalPeriodEntryDO selectLatestByXianyuOrderId(Long xianyuOrderId) {
        return selectOne(new LambdaQueryWrapper<XianyuOrderRentalPeriodEntryDO>()
                .eq(XianyuOrderRentalPeriodEntryDO::getXianyuOrderId, xianyuOrderId)
                .orderByDesc(XianyuOrderRentalPeriodEntryDO::getId)
                .last("LIMIT 1"));
    }

    default List<XianyuOrderRentalPeriodEntryDO> selectLatestByXianyuOrderIds(Collection<Long> xianyuOrderIds) {
        List<Long> latestIds = selectObjs(new QueryWrapper<XianyuOrderRentalPeriodEntryDO>()
                .select("MAX(id)")
                .in("xianyu_order_id", xianyuOrderIds)
                .groupBy("xianyu_order_id")).stream()
                .map(id -> ((Number) id).longValue())
                .toList();
        return latestIds.isEmpty() ? List.of() : selectByIds(latestIds);
    }

}
