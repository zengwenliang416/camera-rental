package cn.iocoder.yudao.module.rental.service.admin;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.rental.controller.admin.xianyu.vo.XianyuOrderRemarkReparseRespVO;
import cn.iocoder.yudao.module.rental.integration.xianyu.service.XianyuOrderPersistenceService;
import cn.iocoder.yudao.module.rental.service.SellerRemarkAiFallbackService;
import cn.iocoder.yudao.module.rental.service.SellerRemarkOutcome;
import cn.iocoder.yudao.module.rental.service.xianyu.XianyuSyncLockKey;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;

import java.util.Map;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_ORDER_REPARSE_BUSY;

@Service
public class XianyuOrderRemarkReparseService {

    private static final int MAX_ORDER_COUNT = 10_000;

    private final XianyuOrderPersistenceService orderPersistenceService;
    private final SellerRemarkAiFallbackService aiFallbackService;
    private final RedissonClient redissonClient;

    public XianyuOrderRemarkReparseService(XianyuOrderPersistenceService orderPersistenceService,
                                           SellerRemarkAiFallbackService aiFallbackService,
                                           RedissonClient redissonClient) {
        this.orderPersistenceService = orderPersistenceService;
        this.aiFallbackService = aiFallbackService;
        this.redissonClient = redissonClient;
    }

    public XianyuOrderRemarkReparseRespVO reparse(int maxOrders) {
        Long tenantId = TenantContextHolder.getRequiredTenantId();
        RLock lock = redissonClient.getLock(
                XianyuSyncLockKey.forResource(tenantId, XianyuSyncLockKey.ORDER_RESOURCE));
        if (!lock.tryLock()) {
            throw exception(XIANYU_ORDER_REPARSE_BUSY);
        }
        try {
            return reparseLocked(maxOrders);
        } finally {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        }
    }

    private XianyuOrderRemarkReparseRespVO reparseLocked(int maxOrders) {
        int boundedMax = Math.max(1, Math.min(MAX_ORDER_COUNT, maxOrders));
        aiFallbackService.resume();
        Map<SellerRemarkOutcome, Integer> counts = orderPersistenceService.reparseRentalPeriods(boundedMax);
        return new XianyuOrderRemarkReparseRespVO(
                counts.getOrDefault(SellerRemarkOutcome.RECOGNIZED, 0),
                counts.getOrDefault(SellerRemarkOutcome.INCOMPLETE, 0),
                counts.getOrDefault(SellerRemarkOutcome.AI_UNAVAILABLE, 0));
    }

}
