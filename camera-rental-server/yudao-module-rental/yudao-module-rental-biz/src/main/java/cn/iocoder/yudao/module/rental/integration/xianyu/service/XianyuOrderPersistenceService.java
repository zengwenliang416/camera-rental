package cn.iocoder.yudao.module.rental.integration.xianyu.service;

import cn.iocoder.yudao.module.rental.dal.dataobject.xianyu.XianyuOrderDO;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Local persistence boundary for successful XianGuanJia order-detail responses.
 */
public interface XianyuOrderPersistenceService {

    XianyuOrderDO persistOrderDetail(Long shopId, String rawPayload);

    int backfillMissingRentalPeriods(int limit);

    int reparseRentalPeriods(int limit);

    List<Long> selectOrdersAwaitingRemarkAi(LocalDateTime since, int limit);

    boolean retryRemarkAi(Long orderId);

    boolean advanceOrderCursor(Long shopId, LocalDateTime sourceUpdatedAt, String externalOrderId,
                               LocalDateTime safeUpperBound);

}
