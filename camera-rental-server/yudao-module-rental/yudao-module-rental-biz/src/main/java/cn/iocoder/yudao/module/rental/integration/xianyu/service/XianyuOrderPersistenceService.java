package cn.iocoder.yudao.module.rental.integration.xianyu.service;

import cn.iocoder.yudao.module.rental.dal.dataobject.xianyu.XianyuOrderDO;
import cn.iocoder.yudao.module.rental.service.SellerRemarkOutcome;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Local persistence boundary for successful XianGuanJia order-detail responses.
 */
public interface XianyuOrderPersistenceService {

    XianyuOrderDO persistOrderDetail(Long shopId, String rawPayload);

    int backfillMissingRentalPeriods(int limit);

    Map<SellerRemarkOutcome, Integer> reparseRentalPeriods(int limit);

    List<Long> selectOrdersAwaitingRemarkAi(LocalDateTime since, int limit);

    boolean retryRemarkAi(Long orderId);

    boolean advanceOrderCursor(Long shopId, LocalDateTime sourceUpdatedAt, String externalOrderId,
                               LocalDateTime safeUpperBound);

}
