package cn.iocoder.yudao.module.rental.service.admin;

import cn.hutool.crypto.digest.DigestUtil;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.exception.ErrorCode;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.module.rental.controller.admin.xianyu.vo.XianyuOrderPageReqVO;
import cn.iocoder.yudao.module.rental.controller.admin.xianyu.vo.XianyuOrderRentalPeriodUpdateReqVO;
import cn.iocoder.yudao.module.rental.controller.admin.xianyu.vo.XianyuOrderRentalPeriodUpdateRespVO;
import cn.iocoder.yudao.module.rental.controller.admin.xianyu.vo.XianyuOrderRespVO;
import cn.iocoder.yudao.module.rental.integration.xianyu.service.XianyuChannelIdentifierNormalizer;
import cn.iocoder.yudao.module.rental.integration.xianyu.service.XianyuOrderPayloadParser;
import cn.iocoder.yudao.module.rental.integration.xianyu.service.XianyuOrderPersistenceService;
import cn.iocoder.yudao.module.rental.integration.xianyu.service.XianyuOrderPersistenceServiceImpl;
import cn.iocoder.yudao.module.rental.integration.xianyu.service.XianyuOrderRemarkAiAttemptService;
import cn.iocoder.yudao.module.rental.integration.xianyu.service.XianyuOrderRemarkHistoryService;
import cn.iocoder.yudao.module.rental.integration.xianyu.service.XianyuOrderSyncService;
import cn.iocoder.yudao.module.rental.integration.xianyu.service.XianyuPayloadHasher;
import cn.iocoder.yudao.module.rental.integration.xianyu.service.XianyuSyncCursorAdvancer;
import cn.iocoder.yudao.module.rental.service.SellerRemarkAiFallbackService;
import cn.iocoder.yudao.module.rental.service.SellerRemarkRentalPeriodParser;
import cn.iocoder.yudao.module.rental.service.SellerRemarkRentalPeriodResolver;
import cn.iocoder.yudao.module.rental.service.logistics.XianyuOrderDeliverySyncService;
import cn.iocoder.yudao.module.rental.service.reconciliation.RentalChannelOrderEligibilityPolicy;
import cn.iocoder.yudao.module.rental.service.reconciliation.RentalChannelOrderReconciliationResult;
import cn.iocoder.yudao.module.rental.service.reconciliation.RentalChannelOrderReconciliationService;
import cn.iocoder.yudao.module.rental.service.reconciliation.RentalFulfillmentUpdateGuard;
import cn.iocoder.yudao.module.rental.service.reconciliation.RentalOrderPreparationPolicy;
import cn.iocoder.yudao.module.rental.service.reconciliation.RentalRemarkPlanChangeClassifier;
import cn.iocoder.yudao.module.system.api.user.AdminUserApi;
import cn.iocoder.yudao.module.system.api.user.dto.AdminUserRespDTO;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.fasterxml.jackson.databind.ObjectMapper;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.function.Executable;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_ORDER_NOT_EXISTS;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_RENTAL_PERIOD_BUSY;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_RENTAL_PERIOD_CHANGED_SINCE_OPENED;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_RENTAL_PERIOD_DATE_INVALID;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_RENTAL_PERIOD_DEVICE_RETURNED;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_RENTAL_PERIOD_DISPATCHED_START_CHANGED;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_RENTAL_PERIOD_NOT_RENTAL;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_RENTAL_PERIOD_ORDER_STATE_INVALID;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_RENTAL_PERIOD_SCHEDULE_CONFLICT;
import static cn.iocoder.yudao.module.rental.enums.ErrorCodeConstants.XIANYU_RENTAL_PERIOD_SHIP_DATE_NOT_DISPATCH_DATE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.when;

@EnabledIfEnvironmentVariable(named = "RENTAL_MANUAL_PERIOD_MYSQL_URL",
        matches = "jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/.*")
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        classes = BaseDbUnitTest.Application.class,
        properties = {
                "spring.main.lazy-initialization=true",
                "spring.sql.init.mode=never",
                "mybatis.lazy-initialization=true",
                "yudao.info.base-package=cn.iocoder.yudao.module.rental.dal.mysql",
                "mybatis-plus.global-config.db-config.id-type=AUTO"
        })
@Import({
        XianyuOrderRentalPeriodMysqlTest.Beans.class,
        XianyuOrderRentalPeriodService.class,
        XianyuOrderAdminService.class,
        RentalChannelOrderReconciliationService.class,
        RentalFulfillmentUpdateGuard.class,
        RentalRemarkPlanChangeClassifier.class,
        RentalOrderPreparationPolicy.class,
        RentalChannelOrderEligibilityPolicy.class,
        RentalDeviceLockService.class,
        XianyuOrderPersistenceServiceImpl.class,
        XianyuOrderRemarkHistoryService.class,
        XianyuOrderRemarkAiAttemptService.class,
        XianyuPayloadHasher.class,
        XianyuSyncCursorAdvancer.class,
        SellerRemarkRentalPeriodParser.class,
        SellerRemarkRentalPeriodResolver.class
})
class XianyuOrderRentalPeriodMysqlTest {

    private static final String URL_ENV = "RENTAL_MANUAL_PERIOD_MYSQL_URL";
    private static final String USER_ENV = "RENTAL_MANUAL_PERIOD_MYSQL_USER";
    private static final String PASSWORD_ENV = "RENTAL_MANUAL_PERIOD_MYSQL_PASSWORD";
    private static final String MIGRATION = "sql/mysql/migrations/20270101_067_xianyu_manual_rental_period.sql";
    private static final String ROLLBACK = "sql/mysql/rollback/20270101_067_xianyu_manual_rental_period.rollback.sql";
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final long TENANT_ID = 9L;
    private static final long OTHER_TENANT_ID = 10L;
    private static final long SHOP_ID = 20L;
    private static final long STAFF_A = 101L;
    private static final long STAFF_B = 102L;
    private static final long SHIP_ROLE_ID = 9901L;
    private static final String ITEM_ID = "FAKE-MP-ITEM";
    private static final LocalDateTime ORDER_TIME = LocalDateTime.of(2027, 1, 5, 10, 0);
    private static final LocalDate ORDER_DATE = ORDER_TIME.toLocalDate();
    private static final LocalDate SHIP = LocalDate.of(2027, 1, 10);
    private static final LocalDate RECEIVE = LocalDate.of(2027, 1, 11);
    private static final LocalDate RETURN = LocalDate.of(2027, 1, 15);
    private static final String SHIP_AND_RETURN_REMARK = "发货1.10 发回1.15";
    private static final String FULL_REMARK = "发货1.10 收货1.11 发回1.15";

    @DynamicPropertySource
    static void mysqlProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", XianyuOrderRentalPeriodMysqlTest::jdbcUrl);
        registry.add("spring.datasource.username", () -> System.getenv(USER_ENV));
        registry.add("spring.datasource.password", () -> System.getenv(PASSWORD_ENV));
        registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
    }

    @Autowired
    private XianyuOrderRentalPeriodService periods;
    @Autowired
    private XianyuOrderPersistenceService persistence;
    @Autowired
    private RentalChannelOrderReconciliationService reconciliation;
    @Autowired
    private XianyuOrderAdminService orderAdmin;
    @Autowired
    private MybatisPlusInterceptor interceptor;
    @Autowired
    private DataSource dataSource;
    @MockitoBean
    private AdminUserApi adminUserApi;
    @MockitoBean
    private SellerRemarkAiFallbackService aiFallbackService;
    @MockitoBean
    private XianyuOrderDeliverySyncService deliverySyncService;
    @MockitoBean
    private XianyuOrderSyncService orderSyncService;

    private JdbcTemplate db;
    private int syncRound;

    @BeforeEach
    void setUp() throws Exception {
        signIn(STAFF_A);
        if (interceptor.getInterceptors().stream().noneMatch(TenantLineInnerInterceptor.class::isInstance)) {
            interceptor.addInnerInterceptor(new TenantLineInnerInterceptor(new TenantLineHandler() {
                @Override
                public Expression getTenantId() {
                    return new LongValue(TenantContextHolder.getRequiredTenantId());
                }
            }));
        }
        db = new JdbcTemplate(dataSource);
        migrateRollBackAndMigrateAgain();
        for (String table : List.of("rental_device_assignment", "rental_schedule", "rental_device_lock",
                "rental_manual_review", "rental_order_item", "rental_order", "rental_channel_product_sku_mapping",
                "rental_channel_product_rule", "rental_device_model", "rental_device", "xianyu_order_remark_history",
                "xianyu_order_remark_ai_attempt", "xianyu_order_rental_period_entry", "xianyu_raw_payload",
                "xianyu_order")) {
            db.update("DELETE FROM " + table);
        }
        db.update("DELETE FROM system_role_menu WHERE role_id = ?", SHIP_ROLE_ID);
        insertDevice(1L, "FAKE-P4-01", "AVAILABLE");
        insertDevice(2L, "FAKE-P4-02", "AVAILABLE");
        syncRound = 0;
        when(adminUserApi.getUserMap(anyCollection())).thenAnswer(invocation -> {
            Map<Long, AdminUserRespDTO> users = new HashMap<>();
            for (Long id : invocation.<Collection<Long>>getArgument(0)) {
                AdminUserRespDTO user = new AdminUserRespDTO();
                user.setId(id);
                user.setNickname("员工" + id);
                users.put(id, user);
            }
            return users;
        });
    }

    @AfterEach
    void tearDown() {
        signOut();
    }

    @Test
    void fillingTheMissingReceiveDateMakesTheOrderReadyAndShowsWhoFilledIt() {
        configureProductRule();
        long channelOrderId = sync("FAKE-MP-1", SHIP_AND_RETURN_REMARK);
        long rentalOrderId = rentalOrderId(channelOrderId);
        assertEquals("WAITING_REMARK", value("rental_order", "preparation_status", rentalOrderId, String.class));

        XianyuOrderRentalPeriodUpdateRespVO saved = periods.updateRentalPeriod(
                openedNow(channelOrderId, SHIP, RECEIVE, RETURN));

        assertEquals(channelOrderId, saved.getChannelOrderId());
        assertEquals(rentalOrderId, saved.getRentalOrderId());
        assertEquals("READY", saved.getPreparationStatus());
        assertEquals("MANUAL", saved.getRentalPeriodSource());
        assertEquals("INITIAL", saved.getChangeType());
        assertEquals(LocalDate.of(2027, 1, 12), saved.getBillableStartDate());
        assertEquals(RETURN, saved.getBillableEndDate());
        assertEquals(SHIP, saved.getOccupyStartDate());
        assertEquals(RETURN.plusDays(1), saved.getOccupyEndDateExclusive());
        assertEquals(RETURN, saved.getExpectedSendBackDate());
        assertFalse(saved.getOccupancyHeldUntilReturn());

        assertChannelPlan(channelOrderId, "MANUAL", SHIP, RECEIVE, RETURN);
        assertEquals("READY", value("xianyu_order", "preparation_status", channelOrderId, String.class));
        assertInternalPlan(rentalOrderId, LocalDate.of(2027, 1, 12), RETURN, SHIP, RETURN.plusDays(1), RETURN);
        assertEquals("READY", value("rental_order", "preparation_status", rentalOrderId, String.class));
        assertEquals("MANUAL_V1", value("rental_order", "conversion_version", rentalOrderId, String.class));
        assertEquals(1, count("xianyu_order_rental_period_entry"));
        Map<String, Object> entry = db.queryForMap("SELECT * FROM xianyu_order_rental_period_entry");
        assertEquals(String.valueOf(STAFF_A), entry.get("creator"));
        assertEquals("INITIAL", entry.get("change_type"));
        assertEquals(rentalOrderId, ((Number) entry.get("rental_order_id")).longValue());
        assertEquals(channelOrderId, ((Number) entry.get("xianyu_order_id")).longValue());
        assertEquals(TENANT_ID, ((Number) entry.get("tenant_id")).longValue());
        assertEquals(SHIP, entryDate("ship_date"));
        assertEquals(RECEIVE, entryDate("receive_date"));
        assertEquals(RETURN, entryDate("return_date"));
        assertEquals(LocalDate.of(2027, 1, 12), entryDate("billable_start_date"));
        assertEquals(RETURN, entryDate("billable_end_date"));
        assertEquals(0, count("rental_manual_review"));

        XianyuOrderPageReqVO pageReq = new XianyuOrderPageReqVO();
        pageReq.setExternalOrderId("FAKE-MP-1");
        PageResult<XianyuOrderRespVO> page = orderAdmin.getOrderPage(pageReq);
        assertEquals(1, page.getList().size());
        XianyuOrderRespVO row = page.getList().get(0);
        assertEquals("MANUAL", row.getRentalPeriodSource());
        assertEquals(SHIP, row.getShipDate());
        assertEquals(RECEIVE, row.getReceiveDate());
        assertEquals(RETURN, row.getReturnDate());
        assertEquals(SHIP, row.getPrefillShipDate());
        assertNull(row.getPrefillReceiveDate());
        assertEquals(RETURN, row.getPrefillReturnDate());
        assertEquals("员工" + STAFF_A, row.getManualPeriodUpdaterName());
        assertEquals(db.queryForObject("SELECT create_time FROM xianyu_order_rental_period_entry",
                LocalDateTime.class), row.getManualPeriodUpdatedAt());
        assertEquals(db.queryForObject("SELECT id FROM xianyu_order_rental_period_entry", Long.class),
                row.getManualPeriodEntryId());
        assertEquals(DigestUtil.sha256Hex(SHIP_AND_RETURN_REMARK),
                db.queryForObject("SELECT seller_remark_sha256 FROM xianyu_order_rental_period_entry", String.class));
    }

    @Test
    void datesMustRunFromTheOrderDayThroughReceiveToALaterReturnWithinAYear() {
        configureProductRule();
        long channelOrderId = sync("FAKE-MP-2", SHIP_AND_RETURN_REMARK);

        assertRejected(XIANYU_RENTAL_PERIOD_DATE_INVALID,
                () -> periods.updateRentalPeriod(openedNow(channelOrderId, SHIP, RECEIVE, RECEIVE)), "发回日");
        assertRejected(XIANYU_RENTAL_PERIOD_DATE_INVALID,
                () -> periods.updateRentalPeriod(openedNow(channelOrderId, SHIP.minusYears(1), RECEIVE, RETURN)),
                ORDER_DATE.toString());
        assertRejected(XIANYU_RENTAL_PERIOD_DATE_INVALID,
                () -> periods.updateRentalPeriod(openedNow(channelOrderId, ORDER_DATE.minusDays(1), RECEIVE, RETURN)),
                ORDER_DATE.toString());
        assertRejected(XIANYU_RENTAL_PERIOD_DATE_INVALID,
                () -> periods.updateRentalPeriod(openedNow(channelOrderId, SHIP, RECEIVE,
                        ORDER_DATE.plusYears(1).plusDays(1))), ORDER_DATE.toString(), "一年");
        assertRejected(XIANYU_RENTAL_PERIOD_DATE_INVALID,
                () -> periods.updateRentalPeriod(openedNow(channelOrderId, SHIP, SHIP.minusDays(1), RETURN)),
                "收货日");
        assertRejected(XIANYU_RENTAL_PERIOD_DATE_INVALID,
                () -> periods.updateRentalPeriod(openedNow(channelOrderId, SHIP, RECEIVE, RECEIVE.minusDays(1))),
                "发回日");

        XianyuOrderRentalPeriodUpdateRespVO sameCity = periods.updateRentalPeriod(
                openedNow(channelOrderId, SHIP, SHIP, RETURN));

        assertEquals("READY", sameCity.getPreparationStatus());
        assertEquals(SHIP.plusDays(1), sameCity.getBillableStartDate());
        assertChannelPlan(channelOrderId, "MANUAL", SHIP, SHIP, RETURN);
        assertEquals(1, count("xianyu_order_rental_period_entry"));

        periods.updateRentalPeriod(openedNow(channelOrderId, SHIP, SHIP, ORDER_DATE.plusYears(1)));

        assertChannelPlan(channelOrderId, "MANUAL", SHIP, SHIP, ORDER_DATE.plusYears(1));
    }

    @Test
    void refundedClosedCanceledSettledReturnedAndForeignOrdersAreRejected() {
        configureProductRule();
        long refunded = sync("FAKE-MP-3A", SHIP_AND_RETURN_REMARK);
        db.update("UPDATE xianyu_order SET refund_status = 5 WHERE id = ?", refunded);
        long closed = sync("FAKE-MP-3B", SHIP_AND_RETURN_REMARK);
        db.update("UPDATE xianyu_order SET order_status = '24' WHERE id = ?", closed);
        long canceled = sync("FAKE-MP-3C", SHIP_AND_RETURN_REMARK);
        db.update("UPDATE rental_order SET status = 'CANCELED' WHERE id = ?", rentalOrderId(canceled));
        long settled = sync("FAKE-MP-3D", SHIP_AND_RETURN_REMARK);
        db.update("UPDATE rental_order SET settled_at = ? WHERE id = ?", ORDER_TIME.plusDays(20),
                rentalOrderId(settled));
        long returned = sync("FAKE-MP-3E", FULL_REMARK);
        db.update("""
                INSERT INTO rental_device_assignment(id, tenant_id, rental_order_id, rental_order_item_id, device_id,
                    idempotency_key, assigned_at, status, returned_at, inspection_completed_at)
                VALUES (1, ?, ?, ?, 1, 'fake-mp-assign-1', ?, 'RETURNED', ?, ?)
                """, TENANT_ID, rentalOrderId(returned), itemId(returned), ORDER_TIME.plusDays(4),
                ORDER_TIME.plusDays(11), ORDER_TIME.plusDays(12));
        long awaitingInspection = sync("FAKE-MP-3F", FULL_REMARK);
        db.update("UPDATE rental_device SET status = 'RENTED' WHERE id = 2");
        assign(2L, rentalOrderId(awaitingInspection), itemId(awaitingInspection), 2L, "DISPATCHED", SHIP,
                RETURN.plusDays(1));
        db.update("UPDATE rental_device_assignment SET returned_at = ?, inspection_result = 'PENDING' WHERE id = 2",
                ORDER_TIME.plusDays(11));
        db.update("""
                INSERT INTO rental_device_lock(tenant_id, device_id, lock_type, reason, rental_order_id,
                    rental_order_item_id, source_type, start_time, status)
                VALUES (?, 2, 'RETURN_INSPECTION', 'WAREHOUSE_RECEIVED', ?, ?, 'SYSTEM', ?, 'ACTIVE')
                """, TENANT_ID, rentalOrderId(awaitingInspection), itemId(awaitingInspection),
                ORDER_TIME.plusDays(11));
        long foreign = insertForeignTenantOrder();

        assertRejected(XIANYU_RENTAL_PERIOD_ORDER_STATE_INVALID,
                () -> periods.updateRentalPeriod(openedNow(refunded, SHIP, RECEIVE, RETURN)), "已退款");
        assertRejected(XIANYU_RENTAL_PERIOD_ORDER_STATE_INVALID,
                () -> periods.updateRentalPeriod(openedNow(closed, SHIP, RECEIVE, RETURN)), "已关闭");
        assertRejected(XIANYU_RENTAL_PERIOD_ORDER_STATE_INVALID,
                () -> periods.updateRentalPeriod(openedNow(canceled, SHIP, RECEIVE, RETURN)), "已取消");
        assertRejected(XIANYU_RENTAL_PERIOD_ORDER_STATE_INVALID,
                () -> periods.updateRentalPeriod(openedNow(settled, SHIP, RECEIVE, RETURN)), "已结算");
        assertRejected(XIANYU_RENTAL_PERIOD_DEVICE_RETURNED,
                () -> periods.updateRentalPeriod(openedNow(returned, SHIP, RECEIVE, RETURN.minusDays(2))));
        assertRejected(XIANYU_RENTAL_PERIOD_DEVICE_RETURNED,
                () -> periods.updateRentalPeriod(openedNow(awaitingInspection, SHIP, RECEIVE, RETURN.plusDays(2))));
        assertRejected(XIANYU_ORDER_NOT_EXISTS,
                () -> periods.updateRentalPeriod(request(foreign, SHIP, RECEIVE, RETURN, null, null, null)));
    }

    @Test
    void orderWithoutModelKeepsTheFilledDatesAndBecomesReadyOnceTheModelIsConfigured() {
        long channelOrderId = sync("FAKE-MP-4", SHIP_AND_RETURN_REMARK);
        long rentalOrderId = rentalOrderId(channelOrderId);

        XianyuOrderRentalPeriodUpdateRespVO saved = periods.updateRentalPeriod(
                openedNow(channelOrderId, SHIP, RECEIVE, RETURN));

        assertEquals("WAITING_MODEL", saved.getPreparationStatus());
        assertEquals("WAITING_MODEL", value("rental_order", "preparation_status", rentalOrderId, String.class));
        assertInternalPlan(rentalOrderId, RECEIVE.plusDays(1), RETURN, SHIP, RETURN.plusDays(1), RETURN);

        configureProductRule();
        RentalChannelOrderReconciliationResult result = reconciliation.reconcile(channelOrderId);

        assertEquals("CONVERTED", result.status());
        assertEquals("READY", value("rental_order", "preparation_status", rentalOrderId, String.class));
        assertEquals("P4", db.queryForObject("SELECT equipment_model_code FROM rental_order_item WHERE rental_order_id = ?",
                String.class, rentalOrderId));
        assertChannelPlan(channelOrderId, "MANUAL", SHIP, RECEIVE, RETURN);
        assertInternalPlan(rentalOrderId, RECEIVE.plusDays(1), RETURN, SHIP, RETURN.plusDays(1), RETURN);
    }

    @Test
    void refillingBeforeAnyDeviceIsAssignedRewritesTheWholePlanIncludingAnEarlierReturn() {
        configureProductRule();
        long channelOrderId = sync("FAKE-MP-5", SHIP_AND_RETURN_REMARK);
        long rentalOrderId = rentalOrderId(channelOrderId);
        periods.updateRentalPeriod(openedNow(channelOrderId, SHIP, RECEIVE, RETURN));

        XianyuOrderRentalPeriodUpdateRespVO refilled = periods.updateRentalPeriod(
                openedNow(channelOrderId, SHIP, RECEIVE, RETURN.minusDays(2)));

        assertEquals("EARLY_RETURN", refilled.getChangeType());
        assertFalse(refilled.getOccupancyHeldUntilReturn());
        assertChannelPlan(channelOrderId, "MANUAL", SHIP, RECEIVE, RETURN.minusDays(2));
        assertInternalPlan(rentalOrderId, RECEIVE.plusDays(1), RETURN.minusDays(2), SHIP, RETURN.minusDays(1),
                RETURN.minusDays(2));
        assertEquals(List.of("INITIAL", "EARLY_RETURN"), db.queryForList(
                "SELECT change_type FROM xianyu_order_rental_period_entry ORDER BY id", String.class));
    }

    @Test
    void shippedBeforeThePlanTheShipDateMustBeTheDispatchDayAndSavingCreatesTheSchedule() {
        configureProductRule();
        long channelOrderId = sync("FAKE-MP-6", SHIP_AND_RETURN_REMARK);
        long rentalOrderId = rentalOrderId(channelOrderId);
        LocalDate dispatchDay = LocalDate.of(2027, 1, 9);
        db.update("UPDATE xianyu_order SET consign_time = ? WHERE id = ?", dispatchDay.atTime(15, 30), channelOrderId);
        db.update("UPDATE rental_device SET status = 'RENTED' WHERE id = 1");
        db.update("""
                INSERT INTO rental_device_assignment(id, tenant_id, rental_order_id, rental_order_item_id, device_id,
                    idempotency_key, assigned_at, status)
                VALUES (1, ?, ?, ?, 1, 'fake-mp-assign-1', ?, 'DISPATCHED_PENDING_PLAN')
                """, TENANT_ID, rentalOrderId, itemId(channelOrderId), dispatchDay.atTime(9, 0));

        assertRejected(XIANYU_RENTAL_PERIOD_SHIP_DATE_NOT_DISPATCH_DATE,
                () -> periods.updateRentalPeriod(openedNow(channelOrderId, SHIP, RECEIVE, RETURN)),
                dispatchDay.toString());

        XianyuOrderRentalPeriodUpdateRespVO saved = periods.updateRentalPeriod(
                openedNow(channelOrderId, dispatchDay, RECEIVE, RETURN));

        assertEquals("READY", saved.getPreparationStatus());
        Map<String, Object> assignment = db.queryForMap("SELECT status, schedule_id FROM rental_device_assignment");
        assertEquals("DISPATCHED", assignment.get("status"));
        assertNotNull(assignment.get("schedule_id"));
        Map<String, Object> schedule = db.queryForMap("SELECT * FROM rental_schedule WHERE id = ?",
                assignment.get("schedule_id"));
        assertEquals("EFFECTIVE", schedule.get("status"));
        assertEquals(1L, ((Number) schedule.get("device_id")).longValue());
        assertEquals(rentalOrderId, ((Number) schedule.get("rental_order_id")).longValue());
        assertEquals(dispatchDay, scheduleDate((Number) assignment.get("schedule_id"), "occupy_start_date"));
        assertEquals(RETURN.plusDays(1),
                scheduleDate((Number) assignment.get("schedule_id"), "occupy_end_date_exclusive"));
        assertChannelPlan(channelOrderId, "MANUAL", dispatchDay, RECEIVE, RETURN);
    }

    @Test
    void oneConflictingDeviceRejectsTheWholeSaveAndNamesTheDeviceOrderAndDays() {
        configureProductRule();
        long channelOrderId = sync("FAKE-MP-7", FULL_REMARK);
        long rentalOrderId = rentalOrderId(channelOrderId);
        long itemId = itemId(channelOrderId);
        db.update("UPDATE rental_order_item SET quantity = 2 WHERE id = ?", itemId);
        assign(1L, rentalOrderId, itemId, 1L, "ASSIGNED", SHIP, RETURN.plusDays(1));
        assign(2L, rentalOrderId, itemId, 2L, "ASSIGNED", SHIP, RETURN.plusDays(1));
        insertOtherOrder(900L, "FAKE-OTHER-900");
        db.update("""
                INSERT INTO rental_schedule(id, tenant_id, device_id, rental_order_id, rental_order_item_id,
                    schedule_type, status, occupy_start_date, occupy_end_date_exclusive)
                VALUES (900, ?, 2, 900, 900, 'RENTAL', 'EFFECTIVE', ?, ?)
                """, TENANT_ID, LocalDate.of(2027, 1, 17), LocalDate.of(2027, 1, 20));

        assertRejected(XIANYU_RENTAL_PERIOD_SCHEDULE_CONFLICT,
                () -> periods.updateRentalPeriod(openedNow(channelOrderId, SHIP, RECEIVE, LocalDate.of(2027, 1, 18))),
                "FAKE-P4-02", "FAKE-OTHER-900", "2027-01-17", "2027-01-18");

        assertEquals(RETURN.plusDays(1), scheduleDate(1, "occupy_end_date_exclusive"));
        assertEquals(RETURN.plusDays(1), scheduleDate(2, "occupy_end_date_exclusive"));
        assertChannelPlan(channelOrderId, "REMARK", SHIP, RECEIVE, RETURN);
        assertInternalPlan(rentalOrderId, RECEIVE.plusDays(1), RETURN, SHIP, RETURN.plusDays(1), RETURN);
        assertEquals(0, count("rental_manual_review"));
        assertEquals(0, count("xianyu_order_rental_period_entry"));
    }

    @Test
    void remarkEndingInReplacementDoesNotStopAManualSaveThatOnlyExtendsTheDates() {
        configureProductRule();
        long channelOrderId = sync("FAKE-MP-8", FULL_REMARK);
        long rentalOrderId = rentalOrderId(channelOrderId);
        assign(1L, rentalOrderId, itemId(channelOrderId), 1L, "ASSIGNED", SHIP, RETURN.plusDays(1));
        db.update("UPDATE xianyu_order SET seller_remark = ? WHERE id = ?", FULL_REMARK + " 换机", channelOrderId);

        XianyuOrderRentalPeriodUpdateRespVO saved = periods.updateRentalPeriod(
                openedNow(channelOrderId, SHIP, RECEIVE, RETURN.plusDays(2)));

        assertEquals("EXTENSION", saved.getChangeType());
        assertEquals(RETURN.plusDays(3), scheduleDate(1, "occupy_end_date_exclusive"));
        assertInternalPlan(rentalOrderId, RECEIVE.plusDays(1), RETURN.plusDays(2), SHIP, RETURN.plusDays(3),
                RETURN.plusDays(2));
        assertEquals(0, count("rental_manual_review"));
    }

    @Test
    void saveBasedOnDatesThatChangedAfterOpeningIsRejectedAndNamesWhoChangedThem() {
        configureProductRule();
        long channelOrderId = sync("FAKE-MP-9", SHIP_AND_RETURN_REMARK);
        periods.updateRentalPeriod(openedNow(channelOrderId, SHIP, RECEIVE, RETURN));
        LocalDateTime savedAt = db.queryForObject(
                "SELECT create_time FROM xianyu_order_rental_period_entry", LocalDateTime.class);
        signIn(STAFF_B);

        assertRejected(XIANYU_RENTAL_PERIOD_CHANGED_SINCE_OPENED,
                () -> periods.updateRentalPeriod(request(channelOrderId, SHIP, RECEIVE, RETURN.plusDays(1),
                        null, null, null)),
                "员工" + STAFF_A, savedAt.format(MINUTE));
        assertChannelPlan(channelOrderId, "MANUAL", SHIP, RECEIVE, RETURN);

        long remarkOrderId = sync("FAKE-MP-9B", FULL_REMARK);
        LocalDateTime remarkAppliedAt = db.queryForObject("""
                SELECT create_time FROM xianyu_order_remark_history
                 WHERE xianyu_order_id = ? AND effective_plan = b'1' ORDER BY id DESC LIMIT 1
                """, LocalDateTime.class, remarkOrderId);
        assertRejected(XIANYU_RENTAL_PERIOD_CHANGED_SINCE_OPENED,
                () -> periods.updateRentalPeriod(request(remarkOrderId, SHIP, RECEIVE, RETURN.plusDays(1),
                        null, null, null)),
                "闲鱼备注", remarkAppliedAt.format(MINUTE));
    }

    @Test
    void twentyConcurrentSavesOpenedOnTheSameDatesApplyExactlyOnce() throws Exception {
        assertTrue(AopUtils.isAopProxy(reconciliation), "reconcile must run through the Spring transaction proxy");
        configureProductRule();
        long channelOrderId = sync("FAKE-MP-10", SHIP_AND_RETURN_REMARK);
        long rentalOrderId = rentalOrderId(channelOrderId);
        ExecutorService pool = Executors.newFixedThreadPool(20);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Object>> outcomes = new ArrayList<>();
        try {
            for (int i = 0; i < 20; i++) {
                long staff = 200L + i;
                XianyuOrderRentalPeriodUpdateReqVO req = request(channelOrderId, SHIP, RECEIVE,
                        RECEIVE.plusDays(1 + i), null, null, null);
                outcomes.add(pool.submit(asStaff(staff, () -> {
                    start.await();
                    try {
                        return periods.updateRentalPeriod(req);
                    } catch (ServiceException rejected) {
                        return rejected;
                    }
                })));
            }
            start.countDown();
            List<XianyuOrderRentalPeriodUpdateRespVO> applied = new ArrayList<>();
            for (Future<Object> outcome : outcomes) {
                Object result = outcome.get(120, TimeUnit.SECONDS);
                if (result instanceof XianyuOrderRentalPeriodUpdateRespVO saved) {
                    applied.add(saved);
                } else {
                    ServiceException rejected = (ServiceException) result;
                    assertTrue(rejected.getCode().equals(XIANYU_RENTAL_PERIOD_CHANGED_SINCE_OPENED.getCode())
                            || rejected.getCode().equals(XIANYU_RENTAL_PERIOD_BUSY.getCode()), rejected.getMessage());
                }
            }
            assertEquals(1, applied.size());
            LocalDate winningReturn = applied.get(0).getBillableEndDate();
            assertEquals(1, count("xianyu_order_rental_period_entry"));
            assertEquals(winningReturn, entryDate("return_date"));
            assertChannelPlan(channelOrderId, "MANUAL", SHIP, RECEIVE, winningReturn);
            assertInternalPlan(rentalOrderId, RECEIVE.plusDays(1), winningReturn, SHIP, winningReturn.plusDays(1),
                    winningReturn);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void saveWaitsForARunningSyncAndAsksToRetryWhenTheLockIsHeldTooLong() throws Exception {
        configureProductRule();
        long shortHold = sync("FAKE-MP-11A", SHIP_AND_RETURN_REMARK);
        long longHold = sync("FAKE-MP-11B", SHIP_AND_RETURN_REMARK);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch shortLocked = new CountDownLatch(1);
            Future<Long> shortCommit = pool.submit(() -> holdChannelOrderRow(shortHold, 1000, shortLocked));
            assertTrue(shortLocked.await(10, TimeUnit.SECONDS));
            XianyuOrderRentalPeriodUpdateReqVO waitingReq = openedNow(shortHold, SHIP, RECEIVE, RETURN);
            Future<Long> waitedSave = pool.submit(asStaff(STAFF_A, () -> {
                periods.updateRentalPeriod(waitingReq);
                return System.nanoTime();
            }));
            assertTrue(waitedSave.get(60, TimeUnit.SECONDS) > shortCommit.get(60, TimeUnit.SECONDS),
                    "the save must finish only after the sync transaction committed");
            assertChannelPlan(shortHold, "MANUAL", SHIP, RECEIVE, RETURN);

            CountDownLatch longLocked = new CountDownLatch(1);
            Future<Long> longCommit = pool.submit(() -> holdChannelOrderRow(longHold, 4000, longLocked));
            assertTrue(longLocked.await(10, TimeUnit.SECONDS));
            assertRejected(XIANYU_RENTAL_PERIOD_BUSY,
                    () -> periods.updateRentalPeriod(request(longHold, SHIP, RECEIVE, RETURN, null, null, null)));
            longCommit.get(60, TimeUnit.SECONDS);
            assertChannelPlan(longHold, "REMARK", null, null, null);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void laterRemarksKeepTheManualPlanAndOpenOneReviewPerDifferingRemark() {
        configureProductRule();
        long channelOrderId = sync("FAKE-MP-12", SHIP_AND_RETURN_REMARK);
        long rentalOrderId = rentalOrderId(channelOrderId);
        periods.updateRentalPeriod(openedNow(channelOrderId, SHIP, RECEIVE, RETURN));
        int historyBefore = count("xianyu_order_remark_history");

        sync("FAKE-MP-12", FULL_REMARK);

        assertChannelPlan(channelOrderId, "MANUAL", SHIP, RECEIVE, RETURN);
        assertEquals(0, count("rental_manual_review"));
        assertEquals(historyBefore + 1, count("xianyu_order_remark_history"));

        String differentRemark = "发货1.10 收货1.12 发回1.16";
        sync("FAKE-MP-12", differentRemark);
        sync("FAKE-MP-12", differentRemark);
        sync("FAKE-MP-12", differentRemark);

        assertChannelPlan(channelOrderId, "MANUAL", SHIP, RECEIVE, RETURN);
        assertInternalPlan(rentalOrderId, RECEIVE.plusDays(1), RETURN, SHIP, RETURN.plusDays(1), RETURN);
        assertEquals("READY", value("xianyu_order", "preparation_status", channelOrderId, String.class));
        assertEquals("CONVERTED", value("xianyu_order", "conversion_status", channelOrderId, String.class));
        assertEquals(historyBefore + 4, count("xianyu_order_remark_history"));
        assertEquals(1, count("rental_manual_review"));
        Map<String, Object> review = db.queryForMap("SELECT * FROM rental_manual_review");
        assertEquals("MANUAL_PERIOD_REMARK_MISMATCH", review.get("review_type"));
        assertEquals("XIANYU_ORDER", review.get("source_type"));
        assertEquals(channelOrderId + ":20270113-20270116-20270110-20270112-20270116",
                review.get("source_identifier"));
        assertEquals("REMARK_DIFFERS_FROM_MANUAL_PERIOD", review.get("reason_code"));
        assertEquals("OPEN", review.get("status"));
        String message = (String) review.get("reason_message");
        for (String date : List.of("2027-01-10", "2027-01-11", "2027-01-12", "2027-01-15", "2027-01-16")) {
            assertTrue(message.contains(date), message);
        }
        assertFalse(message.contains(differentRemark), message);

        db.update("UPDATE rental_manual_review SET status = 'RESOLVED'");
        sync("FAKE-MP-12", differentRemark);

        assertEquals(1, count("rental_manual_review"));
        assertEquals("RESOLVED", db.queryForObject("SELECT status FROM rental_manual_review", String.class));
        assertChannelPlan(channelOrderId, "MANUAL", SHIP, RECEIVE, RETURN);
    }

    @Test
    void backfillingAnOutdatedRemarkParseKeepsTheManualPlan() {
        configureProductRule();
        long channelOrderId = sync("FAKE-MP-13C", SHIP_AND_RETURN_REMARK);
        periods.updateRentalPeriod(openedNow(channelOrderId, SHIP, RECEIVE, RETURN));
        db.update("UPDATE xianyu_order SET seller_remark = ?, remark_parse_version = 'SELLER_REMARK_V1' WHERE id = ?",
                "发货1.10 收货1.12 发回1.16", channelOrderId);
        int history = historyCount(channelOrderId);

        assertEquals(1, persistence.backfillMissingRentalPeriods(10));

        assertEquals(history + 1, historyCount(channelOrderId));
        assertChannelPlan(channelOrderId, "MANUAL", SHIP, RECEIVE, RETURN);
        assertInternalPlan(rentalOrderId(channelOrderId), RECEIVE.plusDays(1), RETURN, SHIP, RETURN.plusDays(1),
                RETURN);
        assertEquals(1, count("rental_manual_review WHERE review_type = 'MANUAL_PERIOD_REMARK_MISMATCH'"));
    }

    @Test
    void partialRemarkChangingADateAfterTheManualSaveOpensOneReview() {
        configureProductRule();
        long channelOrderId = sync("FAKE-MP-18", SHIP_AND_RETURN_REMARK);
        periods.updateRentalPeriod(openedNow(channelOrderId, SHIP, RECEIVE, RETURN));

        sync("FAKE-MP-18", "发货1.10 发回1.18");
        sync("FAKE-MP-18", "发货1.10 发回1.18");
        sync("FAKE-MP-18", "发货1.10 发回1.18");

        assertChannelPlan(channelOrderId, "MANUAL", SHIP, RECEIVE, RETURN);
        assertEquals(1, mismatchReviews(channelOrderId));
        String message = db.queryForObject("SELECT reason_message FROM rental_manual_review", String.class);
        assertTrue(message.contains("2027-01-18") && message.contains("2027-01-15"), message);
    }

    @Test
    void remarkTextUnchangedSinceTheManualSaveOpensNoReviewAndAChangedReceiveDoes() {
        configureProductRule();
        long channelOrderId = sync("FAKE-MP-19", FULL_REMARK);
        periods.updateRentalPeriod(openedNow(channelOrderId, SHIP, RECEIVE.plusDays(1), RETURN));

        sync("FAKE-MP-19", FULL_REMARK);
        sync("FAKE-MP-19", FULL_REMARK);

        assertEquals(0, mismatchReviews(channelOrderId));

        sync("FAKE-MP-19", "发货1月10日 收货1月11日 发回1月15日");

        assertEquals(1, mismatchReviews(channelOrderId));
        assertChannelPlan(channelOrderId, "MANUAL", SHIP, RECEIVE.plusDays(1), RETURN);
    }

    @Test
    void receiptlessExplicitPeriodRemarkMatchingTheManualDatesOpensNoReview() {
        configureProductRule();
        long channelOrderId = sync("FAKE-MP-20", SHIP_AND_RETURN_REMARK);
        periods.updateRentalPeriod(openedNow(channelOrderId, SHIP, RECEIVE, RETURN));

        sync("FAKE-MP-20", "#租期1.12-1.15# 发货1.10 发回1.15");

        assertEquals("SUCCESS", value("xianyu_order", "remark_parse_status", channelOrderId, String.class));
        assertEquals(0, mismatchReviews(channelOrderId));
        assertChannelPlan(channelOrderId, "MANUAL", SHIP, RECEIVE, RETURN);
    }

    @Test
    void damageWrittenAfterTheManualSaveGoesToManualHandlingAndKeepsTheManualDates() {
        configureProductRule();
        long changed = sync("FAKE-MP-21A", SHIP_AND_RETURN_REMARK);
        periods.updateRentalPeriod(openedNow(changed, SHIP, RECEIVE, RETURN));

        sync("FAKE-MP-21A", SHIP_AND_RETURN_REMARK + " 损坏");

        assertChannelPlan(changed, "MANUAL", SHIP, RECEIVE, RETURN);
        assertInternalPlan(rentalOrderId(changed), RECEIVE.plusDays(1), RETURN, SHIP, RETURN.plusDays(1), RETURN);
        assertEquals("REVIEW_REQUIRED", value("xianyu_order", "preparation_status", changed, String.class));
        assertEquals("REMARK_DAMAGE_REVIEW", db.queryForObject("""
                SELECT reason_code FROM rental_manual_review
                 WHERE review_type = 'FULFILLMENT_UPDATE' AND source_identifier = ?
                """, String.class, String.valueOf(changed)));

        long unchanged = sync("FAKE-MP-21B", SHIP_AND_RETURN_REMARK + " 遗失");
        periods.updateRentalPeriod(openedNow(unchanged, SHIP, RECEIVE, RETURN));
        int reviews = count("rental_manual_review WHERE source_identifier LIKE '" + unchanged + "%'");
        String preparation = value("xianyu_order", "preparation_status", unchanged, String.class);

        sync("FAKE-MP-21B", SHIP_AND_RETURN_REMARK + " 遗失");

        assertEquals(reviews, count("rental_manual_review WHERE source_identifier LIKE '" + unchanged + "%'"));
        assertEquals(preparation, value("xianyu_order", "preparation_status", unchanged, String.class));
        assertChannelPlan(unchanged, "MANUAL", SHIP, RECEIVE, RETURN);
    }

    @Test
    void shippedReceiptlessExplicitPeriodOrderAcceptsTheReceiveDateAndAnExtension() {
        configureProductRule();
        long channelOrderId = sync("FAKE-MP-22", "#租期1.12-1.15# 发货1.10 发回1.15");
        long rentalOrderId = rentalOrderId(channelOrderId);
        assertNull(value("xianyu_order", "receive_date", channelOrderId, LocalDate.class));
        db.update("UPDATE rental_device SET status = 'RENTED' WHERE id = 1");
        assign(1L, rentalOrderId, itemId(channelOrderId), 1L, "DISPATCHED", SHIP, RETURN.plusDays(1));

        XianyuOrderRentalPeriodUpdateRespVO filled = periods.updateRentalPeriod(
                openedNow(channelOrderId, SHIP, RECEIVE, RETURN));

        assertEquals("UNCHANGED", filled.getChangeType());
        assertChannelPlan(channelOrderId, "MANUAL", SHIP, RECEIVE, RETURN);

        XianyuOrderRentalPeriodUpdateRespVO extended = periods.updateRentalPeriod(
                openedNow(channelOrderId, SHIP, RECEIVE, RETURN.plusDays(2)));

        assertEquals("EXTENSION", extended.getChangeType());
        assertEquals(RETURN.plusDays(3), scheduleDate(1, "occupy_end_date_exclusive"));
        assertInternalPlan(rentalOrderId, RECEIVE.plusDays(1), RETURN.plusDays(2), SHIP, RETURN.plusDays(3),
                RETURN.plusDays(2));
    }

    @Test
    void saveOpenedBeforeOtherSavesIsRejectedEvenAfterTheDatesWereChangedBack() {
        configureProductRule();
        long channelOrderId = sync("FAKE-MP-23", SHIP_AND_RETURN_REMARK);
        periods.updateRentalPeriod(openedNow(channelOrderId, SHIP, RECEIVE, RETURN));
        XianyuOrderRentalPeriodUpdateReqVO openedEarlier = openedNow(channelOrderId, SHIP, RECEIVE,
                RETURN.plusDays(3));
        signIn(STAFF_B);
        periods.updateRentalPeriod(openedNow(channelOrderId, SHIP, RECEIVE, RETURN.plusDays(1)));
        periods.updateRentalPeriod(openedNow(channelOrderId, SHIP, RECEIVE, RETURN));
        signIn(STAFF_A);

        assertRejected(XIANYU_RENTAL_PERIOD_CHANGED_SINCE_OPENED,
                () -> periods.updateRentalPeriod(openedEarlier), "员工" + STAFF_B);

        assertChannelPlan(channelOrderId, "MANUAL", SHIP, RECEIVE, RETURN);
        assertEquals(3, count("xianyu_order_rental_period_entry"));
    }

    @Test
    void reparseAndRemarkAiRetryNoLongerPickManualOrders() {
        long remarkOrderId = sync("FAKE-MP-13A", SHIP_AND_RETURN_REMARK);
        long manualOrderId = sync("FAKE-MP-13B", SHIP_AND_RETURN_REMARK);
        periods.updateRentalPeriod(openedNow(manualOrderId, SHIP, RECEIVE, RETURN));

        assertEquals(List.of(remarkOrderId),
                persistence.selectOrdersAwaitingRemarkAi(ORDER_TIME.minusDays(1), 10));
        int manualHistory = historyCount(manualOrderId);
        int remarkHistory = historyCount(remarkOrderId);

        assertEquals(1, persistence.reparseRentalPeriods(100));

        assertEquals(manualHistory, historyCount(manualOrderId));
        assertEquals(remarkHistory + 1, historyCount(remarkOrderId));
        assertChannelPlan(manualOrderId, "MANUAL", SHIP, RECEIVE, RETURN);
    }

    @Test
    void assignedButNotShippedOrderCanMoveTheReturnEarlierAndTheScheduleShrinks() {
        configureProductRule();
        long channelOrderId = sync("FAKE-MP-14", FULL_REMARK);
        long rentalOrderId = rentalOrderId(channelOrderId);
        assign(1L, rentalOrderId, itemId(channelOrderId), 1L, "ASSIGNED", SHIP, RETURN.plusDays(1));

        XianyuOrderRentalPeriodUpdateRespVO saved = periods.updateRentalPeriod(
                openedNow(channelOrderId, SHIP, RECEIVE, RETURN.minusDays(2)));

        assertEquals("EARLY_RETURN", saved.getChangeType());
        assertFalse(saved.getOccupancyHeldUntilReturn());
        assertEquals(RETURN.minusDays(1), scheduleDate(1, "occupy_end_date_exclusive"));
        assertInternalPlan(rentalOrderId, RECEIVE.plusDays(1), RETURN.minusDays(2), SHIP, RETURN.minusDays(1),
                RETURN.minusDays(2));
        assertChannelPlan(channelOrderId, "MANUAL", SHIP, RECEIVE, RETURN.minusDays(2));
    }

    @Test
    void shippedOrderHoldsOccupancyOnEarlyReturnRejectsNewStartAndExtendsWhenFree() {
        configureProductRule();
        long channelOrderId = sync("FAKE-MP-15", FULL_REMARK);
        long rentalOrderId = rentalOrderId(channelOrderId);
        db.update("UPDATE rental_device SET status = 'RENTED' WHERE id = 1");
        assign(1L, rentalOrderId, itemId(channelOrderId), 1L, "DISPATCHED", SHIP, RETURN.plusDays(1));

        XianyuOrderRentalPeriodUpdateRespVO early = periods.updateRentalPeriod(
                openedNow(channelOrderId, SHIP, RECEIVE, RETURN.minusDays(2)));

        assertTrue(early.getOccupancyHeldUntilReturn());
        assertEquals(RETURN.minusDays(2), early.getExpectedSendBackDate());
        assertEquals(RETURN.plusDays(1), scheduleDate(1, "occupy_end_date_exclusive"));
        assertInternalPlan(rentalOrderId, RECEIVE.plusDays(1), RETURN, SHIP, RETURN.plusDays(1), RETURN.minusDays(2));
        assertChannelPlan(channelOrderId, "MANUAL", SHIP, RECEIVE, RETURN.minusDays(2));

        XianyuOrderRentalPeriodUpdateRespVO lessEarly = periods.updateRentalPeriod(
                openedNow(channelOrderId, SHIP, RECEIVE, RETURN.minusDays(1)));

        assertEquals("EARLY_RETURN", lessEarly.getChangeType());
        assertTrue(lessEarly.getOccupancyHeldUntilReturn());
        assertEquals(RETURN.plusDays(1), scheduleDate(1, "occupy_end_date_exclusive"));
        assertInternalPlan(rentalOrderId, RECEIVE.plusDays(1), RETURN, SHIP, RETURN.plusDays(1), RETURN.minusDays(1));
        assertChannelPlan(channelOrderId, "MANUAL", SHIP, RECEIVE, RETURN.minusDays(1));

        XianyuOrderRentalPeriodUpdateRespVO backToPlan = periods.updateRentalPeriod(
                openedNow(channelOrderId, SHIP, RECEIVE, RETURN));

        assertEquals("UNCHANGED", backToPlan.getChangeType());
        assertFalse(backToPlan.getOccupancyHeldUntilReturn());
        assertEquals(RETURN, backToPlan.getExpectedSendBackDate());
        assertEquals(RETURN.plusDays(1), scheduleDate(1, "occupy_end_date_exclusive"));
        assertInternalPlan(rentalOrderId, RECEIVE.plusDays(1), RETURN, SHIP, RETURN.plusDays(1), RETURN);
        assertChannelPlan(channelOrderId, "MANUAL", SHIP, RECEIVE, RETURN);

        assertRejected(XIANYU_RENTAL_PERIOD_DISPATCHED_START_CHANGED,
                () -> periods.updateRentalPeriod(openedNow(channelOrderId, SHIP, RECEIVE.plusDays(1),
                        RETURN)));

        XianyuOrderRentalPeriodUpdateRespVO extended = periods.updateRentalPeriod(
                openedNow(channelOrderId, SHIP, RECEIVE, RETURN.plusDays(3)));

        assertEquals("EXTENSION", extended.getChangeType());
        assertFalse(extended.getOccupancyHeldUntilReturn());
        assertEquals(RETURN.plusDays(4), scheduleDate(1, "occupy_end_date_exclusive"));
        assertInternalPlan(rentalOrderId, RECEIVE.plusDays(1), RETURN.plusDays(3), SHIP, RETURN.plusDays(4),
                RETURN.plusDays(3));
        assertEquals(4, count("xianyu_order_rental_period_entry"));
    }

    @Test
    void shippedOrderWhoseProductNoLongerCreatesRentalsRejectsAnEarlierReturnInsteadOfClaimingIt() {
        configureProductRule();
        long channelOrderId = sync("FAKE-MP-15B", FULL_REMARK);
        long rentalOrderId = rentalOrderId(channelOrderId);
        db.update("UPDATE rental_device SET status = 'RENTED' WHERE id = 1");
        assign(1L, rentalOrderId, itemId(channelOrderId), 1L, "DISPATCHED", SHIP, RETURN.plusDays(1));
        db.update("UPDATE rental_channel_product_rule SET handling_policy = 'CONFIG_SKIPPED' WHERE id = 1");

        assertRejected(XIANYU_RENTAL_PERIOD_NOT_RENTAL,
                () -> periods.updateRentalPeriod(openedNow(channelOrderId, SHIP, RECEIVE, RETURN.minusDays(2))));
    }

    @Test
    void syncKeepsEachOrdersPlanSourceAndRemarkOrdersFollowTheirRemarkAsBefore() {
        configureProductRule();
        long remarkOrderId = sync("FAKE-MP-16A", FULL_REMARK);
        sync("FAKE-MP-16A", "发货1.10 收货1.11 发回1.17");

        assertChannelPlan(remarkOrderId, "REMARK", SHIP, RECEIVE, RETURN.plusDays(2));
        assertInternalPlan(rentalOrderId(remarkOrderId), RECEIVE.plusDays(1), RETURN.plusDays(2), SHIP,
                RETURN.plusDays(3), RETURN.plusDays(2));
        assertEquals(List.of(true, true), db.queryForList("""
                SELECT effective_plan FROM xianyu_order_remark_history WHERE xianyu_order_id = ? ORDER BY id
                """, Boolean.class, remarkOrderId));

        long manualOrderId = sync("FAKE-MP-16B", SHIP_AND_RETURN_REMARK);
        periods.updateRentalPeriod(openedNow(manualOrderId, SHIP, RECEIVE, RETURN));
        sync("FAKE-MP-16B", SHIP_AND_RETURN_REMARK);

        assertChannelPlan(manualOrderId, "MANUAL", SHIP, RECEIVE, RETURN);
        assertInternalPlan(rentalOrderId(manualOrderId), RECEIVE.plusDays(1), RETURN, SHIP, RETURN.plusDays(1), RETURN);
        assertEquals(0, count("rental_manual_review"));
    }

    @Test
    void migrationIsAdditiveRepeatableAndRollbackKeepsTheFilledDates() throws Exception {
        runScript(ROLLBACK);
        db.update("""
                INSERT INTO xianyu_order
                    (id, tenant_id, shop_id, external_order_id, xianyu_item_id, preparation_status, order_status,
                     pay_amount, currency, seller_remark, remark_parse_status, rental_period_status,
                     conversion_status, creator, updater, deleted)
                VALUES (500, ?, ?, 'FAKE-MP-OLD', ?, 'WAITING_REMARK', '12', 100, 'CNY', '发货1.10',
                        'PENDING', 'PENDING', 'PENDING', 'system', 'system', b'0')
                """, TENANT_ID, SHOP_ID, ITEM_ID);
        db.update("""
                INSERT INTO system_role_menu(role_id, menu_id, creator, updater, deleted, tenant_id)
                VALUES (?, 7070, '1', '1', b'0', ?)
                """, SHIP_ROLE_ID, TENANT_ID);

        runScript(MIGRATION);

        assertEquals("REMARK", value("xianyu_order", "rental_period_source", 500L, String.class));
        assertEquals(1, entryTableCount());
        assertEquals(1, count("system_menu WHERE id = 7012 AND permission = 'rental:xianyu:period:update'"
                + " AND parent_id = 7010 AND type = 3"));
        assertEquals(1, shipRoleGrantCount());

        runScript(MIGRATION);

        assertEquals(1, sourceColumnCount());
        assertEquals(1, count("system_menu WHERE id = 7012"));
        assertEquals(1, shipRoleGrantCount());

        configureProductRule();
        long channelOrderId = sync("FAKE-MP-17", FULL_REMARK);
        long rentalOrderId = rentalOrderId(channelOrderId);
        assign(1L, rentalOrderId, itemId(channelOrderId), 1L, "ASSIGNED", SHIP, RETURN.plusDays(1));
        periods.updateRentalPeriod(openedNow(channelOrderId, SHIP, RECEIVE, RETURN.plusDays(2)));

        runScript(ROLLBACK);

        assertEquals(0, sourceColumnCount());
        assertEquals(0, entryTableCount());
        assertEquals(0, count("system_menu WHERE id = 7012"));
        assertEquals(0, count("system_role_menu WHERE menu_id = 7012"));
        assertEquals(RETURN.plusDays(2), value("xianyu_order", "return_date", channelOrderId, LocalDate.class));
        assertEquals(RECEIVE, value("xianyu_order", "receive_date", channelOrderId, LocalDate.class));
        assertInternalPlan(rentalOrderId, RECEIVE.plusDays(1), RETURN.plusDays(2), SHIP, RETURN.plusDays(3),
                RETURN.plusDays(2));
        assertEquals(RETURN.plusDays(3), scheduleDate(1, "occupy_end_date_exclusive"));
        assertEquals(1, count("rental_device_assignment"));

        runScript(MIGRATION);

        assertEquals("REMARK", value("xianyu_order", "rental_period_source", 500L, String.class));
        assertEquals("REMARK", value("xianyu_order", "rental_period_source", channelOrderId, String.class));
        assertEquals(1, entryTableCount());
        assertEquals(0, count("xianyu_order_rental_period_entry"));
        assertEquals(1, shipRoleGrantCount());
    }

    private long sync(String externalOrderId, String remark) {
        syncRound++;
        long orderTime = ORDER_TIME.atZone(ZONE).toEpochSecond();
        long updateTime = ORDER_TIME.plusMinutes(syncRound).atZone(ZONE).toEpochSecond();
        String detail = """
                {"code":0,"data":{"order_no":"%s","order_status":12,"pay_amount":12800,
                "seller_remark":"%s","order_time":%d,"create_time":%d,"update_time":%d,
                "goods":{"product_id":"FAKE-MP-PRODUCT","item_id":"%s"}}}"""
                .formatted(externalOrderId, remark, orderTime, orderTime, updateTime, ITEM_ID);
        return persistence.persistOrderDetail(SHOP_ID, detail).getId();
    }

    private XianyuOrderRentalPeriodUpdateReqVO openedNow(long channelOrderId, LocalDate ship, LocalDate receive,
                                                         LocalDate returned) {
        XianyuOrderRentalPeriodUpdateReqVO request = request(channelOrderId, ship, receive, returned,
                value("xianyu_order", "ship_date", channelOrderId, LocalDate.class),
                value("xianyu_order", "receive_date", channelOrderId, LocalDate.class),
                value("xianyu_order", "return_date", channelOrderId, LocalDate.class));
        request.setExpectedManualPeriodEntryId(latestEntryId(channelOrderId));
        return request;
    }

    private Long latestEntryId(long channelOrderId) {
        return db.queryForObject("SELECT MAX(id) FROM xianyu_order_rental_period_entry WHERE xianyu_order_id = ?",
                Long.class, channelOrderId);
    }

    private int mismatchReviews(long channelOrderId) {
        return count("rental_manual_review WHERE review_type = 'MANUAL_PERIOD_REMARK_MISMATCH'"
                + " AND source_identifier LIKE '" + channelOrderId + ":%'");
    }

    private static XianyuOrderRentalPeriodUpdateReqVO request(long channelOrderId, LocalDate ship, LocalDate receive,
                                                              LocalDate returned, LocalDate expectedShip,
                                                              LocalDate expectedReceive, LocalDate expectedReturn) {
        XianyuOrderRentalPeriodUpdateReqVO request = new XianyuOrderRentalPeriodUpdateReqVO();
        request.setChannelOrderId(channelOrderId);
        request.setShipDate(ship);
        request.setReceiveDate(receive);
        request.setReturnDate(returned);
        request.setExpectedShipDate(expectedShip);
        request.setExpectedReceiveDate(expectedReceive);
        request.setExpectedReturnDate(expectedReturn);
        return request;
    }

    private ServiceException assertRejected(ErrorCode expected, Executable save, String... messageParts) {
        String before = state();
        ServiceException rejected = assertThrows(ServiceException.class, save);
        assertEquals(expected.getCode(), rejected.getCode(), rejected.getMessage());
        for (String part : messageParts) {
            assertTrue(rejected.getMessage().contains(part), rejected.getMessage());
        }
        assertEquals(before, state(), "a rejected save must not leave anything behind");
        return rejected;
    }

    private String state() {
        return String.join("\n",
                db.queryForList("""
                        SELECT id, ship_date, receive_date, return_date, billable_start_date, billable_end_date,
                               rental_period_source, preparation_status, preparation_reason_code, conversion_status,
                               rental_order_id, updater
                          FROM xianyu_order ORDER BY id""").toString(),
                db.queryForList("""
                        SELECT id, status, billable_start_date, billable_end_date, occupy_start_date,
                               occupy_end_date_exclusive, expected_send_back_date, preparation_status,
                               preparation_reason_code, conversion_version
                          FROM rental_order ORDER BY id""").toString(),
                db.queryForList("""
                        SELECT id, equipment_model_code, billable_start_date, billable_end_date, occupy_start_date,
                               occupy_end_date_exclusive, expected_send_back_date
                          FROM rental_order_item ORDER BY id""").toString(),
                db.queryForList("""
                        SELECT id, device_id, rental_order_id, status, occupy_start_date, occupy_end_date_exclusive
                          FROM rental_schedule ORDER BY id""").toString(),
                db.queryForList("SELECT id, status, schedule_id FROM rental_device_assignment ORDER BY id").toString(),
                db.queryForList("SELECT id, status FROM rental_device ORDER BY id").toString(),
                db.queryForList("SELECT * FROM xianyu_order_rental_period_entry ORDER BY id").toString(),
                db.queryForList("SELECT * FROM rental_manual_review ORDER BY id").toString(),
                String.valueOf(count("xianyu_order_remark_history")));
    }

    private void assertChannelPlan(long channelOrderId, String source, LocalDate ship, LocalDate receive,
                                   LocalDate returned) {
        assertEquals(source, value("xianyu_order", "rental_period_source", channelOrderId, String.class));
        assertEquals(ship, value("xianyu_order", "ship_date", channelOrderId, LocalDate.class));
        assertEquals(receive, value("xianyu_order", "receive_date", channelOrderId, LocalDate.class));
        assertEquals(returned, value("xianyu_order", "return_date", channelOrderId, LocalDate.class));
        assertEquals(receive == null ? null : receive.plusDays(1),
                value("xianyu_order", "billable_start_date", channelOrderId, LocalDate.class));
        assertEquals(returned, value("xianyu_order", "billable_end_date", channelOrderId, LocalDate.class));
    }

    private void assertInternalPlan(long rentalOrderId, LocalDate billableStart, LocalDate billableEnd,
                                    LocalDate occupyStart, LocalDate occupyEndExclusive, LocalDate expectedSendBack) {
        for (String sql : List.of(
                "SELECT %s FROM rental_order WHERE id = ?",
                "SELECT %s FROM rental_order_item WHERE rental_order_id = ?")) {
            assertEquals(billableStart, date(sql, "billable_start_date", rentalOrderId), sql);
            assertEquals(billableEnd, date(sql, "billable_end_date", rentalOrderId), sql);
            assertEquals(occupyStart, date(sql, "occupy_start_date", rentalOrderId), sql);
            assertEquals(occupyEndExclusive, date(sql, "occupy_end_date_exclusive", rentalOrderId), sql);
            assertEquals(expectedSendBack, date(sql, "expected_send_back_date", rentalOrderId), sql);
        }
    }

    private LocalDate date(String sqlTemplate, String column, long id) {
        return db.queryForObject(sqlTemplate.formatted(column), LocalDate.class, id);
    }

    private <T> T value(String table, String column, long id, Class<T> type) {
        return db.queryForObject("SELECT " + column + " FROM " + table + " WHERE id = ?", type, id);
    }

    private LocalDate entryDate(String column) {
        return db.queryForObject("SELECT " + column + " FROM xianyu_order_rental_period_entry", LocalDate.class);
    }

    private LocalDate scheduleDate(Number scheduleId, String column) {
        return value("rental_schedule", column, scheduleId.longValue(), LocalDate.class);
    }

    private long rentalOrderId(long channelOrderId) {
        return value("xianyu_order", "rental_order_id", channelOrderId, Long.class);
    }

    private long itemId(long channelOrderId) {
        return db.queryForObject("SELECT id FROM rental_order_item WHERE rental_order_id = ?", Long.class,
                rentalOrderId(channelOrderId));
    }

    private int historyCount(long channelOrderId) {
        return count("xianyu_order_remark_history WHERE xianyu_order_id = " + channelOrderId);
    }

    private int count(String from) {
        return db.queryForObject("SELECT COUNT(*) FROM " + from, Integer.class);
    }

    private int sourceColumnCount() {
        return count("information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'xianyu_order'"
                + " AND column_name = 'rental_period_source'");
    }

    private int entryTableCount() {
        return count("information_schema.tables WHERE table_schema = DATABASE()"
                + " AND table_name = 'xianyu_order_rental_period_entry'");
    }

    private int shipRoleGrantCount() {
        return count("system_role_menu WHERE role_id = " + SHIP_ROLE_ID + " AND menu_id = 7012 AND deleted = b'0'");
    }

    private void configureProductRule() {
        db.update("""
                INSERT INTO rental_device_model
                    (id, tenant_id, category_id, model_code, model_name, device_no_prefix,
                     next_sequence, sort_order, enabled, lock_version, creator, updater, deleted)
                VALUES (1, ?, 1, 'P4', 'P4', 'P4', 3, 10, b'1', 0, '', '', b'0')
                """, TENANT_ID);
        db.update("""
                INSERT INTO rental_channel_product_rule
                    (id, tenant_id, shop_id, xianyu_item_id, xgj_product_id, product_title_snapshot,
                     handling_policy, mapping_mode, single_device_model_id, enabled, lock_version,
                     creator, updater, deleted)
                VALUES (1, ?, ?, ?, 'FAKE-MP-PRODUCT', 'FAKE camera rental', 'CREATE_RENTAL', 'SINGLE', 1,
                        b'1', 0, '', '', b'0')
                """, TENANT_ID, SHOP_ID, ITEM_ID);
    }

    private void insertDevice(long id, String deviceNo, String status) {
        db.update("""
                INSERT INTO rental_device(id, tenant_id, device_no, category_code, equipment_model_code, status,
                    warehouse_code, enabled)
                VALUES (?, ?, ?, 'DJI', 'P4', ?, 'A', b'1')
                """, id, TENANT_ID, deviceNo, status);
    }

    private void assign(long id, long rentalOrderId, long itemId, long deviceId, String status,
                        LocalDate occupyStart, LocalDate occupyEndExclusive) {
        db.update("""
                INSERT INTO rental_schedule(id, tenant_id, device_id, rental_order_id, rental_order_item_id,
                    schedule_type, status, occupy_start_date, occupy_end_date_exclusive)
                VALUES (?, ?, ?, ?, ?, 'RENTAL', 'EFFECTIVE', ?, ?)
                """, id, TENANT_ID, deviceId, rentalOrderId, itemId, occupyStart, occupyEndExclusive);
        db.update("""
                INSERT INTO rental_device_assignment(id, tenant_id, rental_order_id, rental_order_item_id, device_id,
                    schedule_id, idempotency_key, assigned_at, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, TENANT_ID, rentalOrderId, itemId, deviceId, id, "fake-mp-assign-" + id,
                occupyStart.atStartOfDay(), status);
    }

    private void insertOtherOrder(long id, String orderNo) {
        db.update("""
                INSERT INTO rental_order(id, tenant_id, order_no, source_type, status, preparation_status,
                    billable_start_date, billable_end_date, occupy_start_date, occupy_end_date_exclusive)
                VALUES (?, ?, ?, 'OFFLINE', 'PENDING_ALLOCATION', 'READY', ?, ?, ?, ?)
                """, id, TENANT_ID, orderNo, LocalDate.of(2027, 1, 17), LocalDate.of(2027, 1, 19),
                LocalDate.of(2027, 1, 17), LocalDate.of(2027, 1, 20));
    }

    private long insertForeignTenantOrder() {
        db.update("""
                INSERT INTO xianyu_order
                    (id, tenant_id, shop_id, external_order_id, xianyu_item_id, preparation_status, order_status,
                     pay_amount, currency, seller_remark, remark_parse_status, rental_period_status,
                     conversion_status, order_time, creator, updater, deleted)
                VALUES (800, ?, 30, 'FAKE-MP-FOREIGN', 'FAKE-MP-FOREIGN-ITEM', 'WAITING_REMARK', '12', 100, 'CNY',
                        '发货1.10', 'PENDING', 'PENDING', 'PENDING', ?, 'system', 'system', b'0')
                """, OTHER_TENANT_ID, ORDER_TIME);
        return 800L;
    }

    private Long holdChannelOrderRow(long channelOrderId, long holdMillis, CountDownLatch locked) throws Exception {
        try (Connection connection = DriverManager.getConnection(
                jdbcUrl(), System.getenv(USER_ENV), System.getenv(PASSWORD_ENV))) {
            connection.setAutoCommit(false);
            try (PreparedStatement lock = connection.prepareStatement(
                    "SELECT id FROM xianyu_order WHERE id = ? FOR UPDATE")) {
                lock.setLong(1, channelOrderId);
                lock.executeQuery().close();
            }
            locked.countDown();
            Thread.sleep(holdMillis);
            connection.commit();
            return System.nanoTime();
        }
    }

    private void migrateRollBackAndMigrateAgain() throws Exception {
        runScript(ROLLBACK);
        assertEquals(0, sourceColumnCount());
        runScript(MIGRATION);
        runScript(MIGRATION);
        assertEquals(1, sourceColumnCount());
        assertEquals(1, entryTableCount());
        assertEquals(1, count("system_menu WHERE id = 7012"));
    }

    private void runScript(String relativePath) throws Exception {
        Path serverRoot = Path.of("").toAbsolutePath();
        while (serverRoot != null && !Files.exists(serverRoot.resolve(MIGRATION))) {
            serverRoot = serverRoot.getParent();
        }
        assertNotNull(serverRoot, "migration script not found above the working directory");
        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection, new EncodedResource(
                    new FileSystemResource(serverRoot.resolve(relativePath)), StandardCharsets.UTF_8));
        }
    }

    private static String jdbcUrl() {
        String url = System.getenv(URL_ENV);
        return url + (url.contains("?") ? "&" : "?") + "sessionVariables=innodb_lock_wait_timeout=2";
    }

    private static <T> Callable<T> asStaff(long staffId, Callable<T> task) {
        return () -> {
            signIn(staffId);
            try {
                return task.call();
            } finally {
                signOut();
            }
        };
    }

    private static void signIn(long staffId) {
        TenantContextHolder.setTenantId(TENANT_ID);
        LoginUser staff = new LoginUser();
        staff.setId(staffId);
        staff.setUserType(UserTypeEnum.ADMIN.getValue());
        staff.setTenantId(TENANT_ID);
        SecurityFrameworkUtils.setLoginUser(staff, new MockHttpServletRequest());
    }

    private static void signOut() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
    }

    @TestConfiguration
    static class Beans {

        @Bean
        XianyuOrderPayloadParser xianyuOrderPayloadParser() {
            return new XianyuOrderPayloadParser(new ObjectMapper(), new XianyuChannelIdentifierNormalizer());
        }

        @Bean("xianyuClock")
        Clock xianyuClock() {
            return Clock.system(ZONE);
        }
    }

}
