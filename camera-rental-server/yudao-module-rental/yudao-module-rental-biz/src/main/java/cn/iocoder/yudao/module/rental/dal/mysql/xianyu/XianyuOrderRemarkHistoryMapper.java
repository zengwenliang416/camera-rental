package cn.iocoder.yudao.module.rental.dal.mysql.xianyu;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.module.rental.dal.dataobject.xianyu.XianyuOrderRemarkHistoryDO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.apache.ibatis.annotations.Mapper;

import java.util.Collection;
import java.util.List;

@Mapper
public interface XianyuOrderRemarkHistoryMapper extends BaseMapperX<XianyuOrderRemarkHistoryDO> {

    default XianyuOrderRemarkHistoryDO selectLatestEffectiveByOrderIdForUpdate(Long xianyuOrderId) {
        return selectOneForUpdate(new LambdaQueryWrapper<XianyuOrderRemarkHistoryDO>()
                .eq(XianyuOrderRemarkHistoryDO::getXianyuOrderId, xianyuOrderId)
                .eq(XianyuOrderRemarkHistoryDO::getEffectivePlan, true)
                .orderByDesc(XianyuOrderRemarkHistoryDO::getId)
                .last("LIMIT 1"));
    }

    default List<XianyuOrderRemarkHistoryDO> selectLatestByXianyuOrderIds(Collection<Long> xianyuOrderIds) {
        List<Long> latestIds = selectObjs(new QueryWrapper<XianyuOrderRemarkHistoryDO>()
                .select("MAX(id)")
                .in("xianyu_order_id", xianyuOrderIds)
                .groupBy("xianyu_order_id")).stream()
                .map(id -> ((Number) id).longValue())
                .toList();
        return latestIds.isEmpty() ? List.of() : selectByIds(latestIds);
    }

}
