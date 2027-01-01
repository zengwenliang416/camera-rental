package cn.iocoder.yudao.module.rental.service.admin;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.rental.controller.admin.xianyu.vo.XianyuOrderRemarkReparseRespVO;
import cn.iocoder.yudao.module.rental.integration.xianyu.service.XianyuOrderPersistenceService;
import cn.iocoder.yudao.module.rental.service.SellerRemarkAiFallbackService;
import cn.iocoder.yudao.module.rental.service.SellerRemarkOutcome;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import java.util.Map;

import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_ORDER_REPARSE_BUSY;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class XianyuOrderRemarkReparseServiceTest {

    private XianyuOrderPersistenceService persistenceService;
    private RedissonClient redissonClient;
    private RLock lock;
    private XianyuOrderRemarkReparseService service;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(9L);
        persistenceService = mock(XianyuOrderPersistenceService.class);
        redissonClient = mock(RedissonClient.class);
        lock = mock(RLock.class);
        when(redissonClient.getLock("camera-rental:xianyu:sync:9:order")).thenReturn(lock);
        service = new XianyuOrderRemarkReparseService(
                persistenceService, mock(SellerRemarkAiFallbackService.class), redissonClient);
    }

    @AfterEach
    void clearTenantContext() {
        TenantContextHolder.clear();
    }

    @Test
    void reparseProcessesCandidatesOnceUnderOrderSyncLock() {
        when(lock.tryLock()).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        when(persistenceService.reparseRentalPeriods(5_000)).thenReturn(Map.of(
                SellerRemarkOutcome.RECOGNIZED, 690, SellerRemarkOutcome.AI_UNAVAILABLE, 10));

        XianyuOrderRemarkReparseRespVO response = service.reparse(5_000);

        assertEquals(new XianyuOrderRemarkReparseRespVO(690, 0, 10), response);
        verify(persistenceService).reparseRentalPeriods(5_000);
        verify(lock).unlock();
    }

    @Test
    void reparseRejectsConcurrentOrderSynchronization() {
        when(lock.tryLock()).thenReturn(false);

        ServiceException exception = assertThrows(ServiceException.class, () -> service.reparse(5_000));

        assertEquals(XIANYU_ORDER_REPARSE_BUSY.getCode(), exception.getCode());
        verify(persistenceService, never()).reparseRentalPeriods(5_000);
        verify(lock, never()).unlock();
    }

}
