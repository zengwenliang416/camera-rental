package cn.iocoder.yudao.module.rental.service.admin;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalDeviceCandidateRespVO;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CarryTrip;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CarryTripLine;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CarryTripSummary;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CheckinRequest;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CheckinResult;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CheckoutRequest;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CommandResult;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.ConcertDetail;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.ConcertDevice;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.ConcertModel;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.ConcertRequest;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.ConcertStaff;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.ConcertSummary;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.Delivery;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.DeviceView;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.Outcome;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.Repair;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.RestoreRequest;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalCarryTripLineMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalCarryTripMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalCustomerMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalDeviceAssignmentMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalDeviceMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalOfflineHandoverMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalOrderMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalScheduleAllocationMapper;
import cn.iocoder.yudao.module.rental.dal.mysql.rental.RentalScheduleMapper;
import cn.iocoder.yudao.module.rental.enums.rental.RentalOfflineHandoverStatusEnum;
import cn.iocoder.yudao.module.rental.service.RentalDeviceAssignmentCommand;
import cn.iocoder.yudao.module.rental.service.RentalDeviceAssignmentException;
import cn.iocoder.yudao.module.rental.service.RentalDeviceAssignmentService;
import cn.iocoder.yudao.module.rental.service.RentalDeviceAssignmentServiceImpl;
import cn.iocoder.yudao.module.rental.service.reconciliation.RentalOrderPreparationPolicy;
import cn.iocoder.yudao.module.system.api.user.AdminUserApi;
import cn.iocoder.yudao.module.system.api.user.dto.AdminUserRespDTO;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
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
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.when;

@EnabledIfEnvironmentVariable(named = "RENTAL_OFFLINE_MYSQL_URL",
        matches = "jdbc:mysql://127\\.0\\.0\\.1:33417/.*")
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        classes = BaseDbUnitTest.Application.class,
        properties = {
                "spring.main.lazy-initialization=true",
                "spring.sql.init.mode=never",
                "mybatis.lazy-initialization=true",
                "yudao.info.base-package=cn.iocoder.yudao.module.rental.dal.mysql",
                "mybatis-plus.global-config.db-config.id-type=AUTO",
                "mybatis-plus.encryptor.password=offline-test-key"
        })
@EnableAspectJAutoProxy(proxyTargetClass = true)
@Import({
        RentalOfflineHandoverMysqlTest.OfflineBeans.class,
        RentalDeviceAssignmentServiceImpl.class,
        RentalDeviceOpsService.class,
        RentalDeviceLockService.class,
        RentalOrderPreparationPolicy.class,
        RentalScheduleAllocationService.class
})
class RentalOfflineHandoverMysqlTest {

    private static final String JDBC_URL_ENV = "RENTAL_OFFLINE_MYSQL_URL";
    private static final String MIGRATION = "sql/mysql/migrations/20261223_063_rental_offline_handover.sql";
    private static final String ROLLBACK = "sql/mysql/rollback/20261223_063_rental_offline_handover.rollback.sql";
    private static final String RESTORE_MIGRATION =
            "sql/mysql/migrations/20261223_064_rental_offline_handover_restore.sql";
    private static final String RESTORE_ROLLBACK =
            "sql/mysql/rollback/20261223_064_rental_offline_handover_restore.rollback.sql";
    private static final String CONCERT_MIGRATION = "sql/mysql/migrations/20261224_065_rental_carry_trip_concert.sql";
    private static final String CONCERT_ROLLBACK =
            "sql/mysql/rollback/20261224_065_rental_carry_trip_concert.rollback.sql";
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final long TENANT_ID = 9L;
    private static final long STAFF_A = 101L;
    private static final long STAFF_B = 102L;
    private static final String MOBILE = "13800000000";
    private static final String MASKED_MOBILE = "138****0000";
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);
    private static final LocalDate SHOW_DAY = TODAY.plusDays(1);
    private static final LocalDateTime NOW = TODAY.atTime(10, 0);

    @DynamicPropertySource
    static void mysqlProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv(JDBC_URL_ENV));
        registry.add("spring.datasource.username", () -> "root");
        registry.add("spring.datasource.password", () -> "");
        registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
    }

    @Autowired
    private RentalOfflineHandoverService handovers;
    @Autowired
    private RentalCarryTripService carryTrips;
    @Autowired
    private RentalCarryConcertService concerts;
    @Autowired
    private RentalDeviceAssignmentService assignments;
    @Autowired
    private RentalScheduleAllocationService allocation;
    @Autowired
    private RentalCustomerMapper customerMapper;
    @Autowired
    private RentalDeviceMapper deviceMapper;
    @Autowired
    private RentalOfflineHandoverMapper handoverMapper;
    @Autowired
    private RentalCarryTripMapper tripMapper;
    @Autowired
    private MutableClock clock;
    @Autowired
    private DeviceStatusUpdatePause pause;
    @Autowired
    private MybatisPlusInterceptor interceptor;
    @Autowired
    private DataSource dataSource;
    @MockitoBean
    private AdminUserApi adminUserApi;

    private JdbcTemplate db;

    @BeforeEach
    void setUp() throws Exception {
        signIn();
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
        for (String table : List.of("rental_device_lock", "rental_device_assignment", "rental_schedule",
                "rental_order_item", "rental_order", "rental_order_delivery", "rental_delivery_device_rel",
                "rental_customer", "rental_device")) {
            db.update("DELETE FROM " + table);
        }
        insertDevice(1L, "AVAILABLE");
        insertDevice(2L, "AVAILABLE");
        clock.set(NOW);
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
        pause.release();
        signOut();
    }

    @Test
    void checkoutRentsTheDeviceAndRecordsStaffTimeCustomerAndReturnDate() {
        CheckoutRequest request = checkoutRequest(1L, "checkout-key-1");
        request.setExpectedReturnDate(TODAY.plusDays(2));

        CommandResult result = handovers.checkout(request, STAFF_A);

        assertEquals(Outcome.APPLIED, result.getOutcome());
        assertEquals("已出库", result.getMessage());
        assertEquals("RENTED", result.getDeviceStatus());
        assertEquals("RENTED", deviceStatus(1L));
        assertEquals("OUT", result.getHandover().getStatus());
        assertEquals("测试客户", result.getHandover().getCustomerName());
        assertEquals("员工" + STAFF_A, result.getHandover().getCheckoutUserName());
        Long handoverId = result.getHandover().getId();
        assertEquals(1L, handoverValue(handoverId, "open_device_id", Long.class));
        assertEquals(STAFF_A, handoverValue(handoverId, "checkout_user_id", Long.class));
        assertEquals(NOW, handoverValue(handoverId, "checkout_time", LocalDateTime.class));
        assertEquals(TODAY.plusDays(2), handoverValue(handoverId, "expected_return_date", LocalDate.class));

        String storedMobile = db.queryForObject("SELECT mobile FROM rental_customer", String.class);
        assertNotNull(storedMobile);
        assertFalse(storedMobile.contains(MOBILE), "rental_customer.mobile must be stored encrypted");
        assertEquals(MOBILE, customerMapper.selectByMobile(MOBILE).getMobile());

        String json = JsonUtils.toJsonString(result);
        assertTrue(json.contains(MASKED_MOBILE));
        assertFalse(json.contains(MOBILE));

        DeviceView view = handovers.getDeviceView(1L);
        assertEquals(RentalOfflineScanDecision.Action.CHECKIN, view.getAction());
        assertEquals(handoverId, view.getHandover().getId());
        assertEquals(NOW, view.getHandover().getCheckoutTime());
    }

    @Test
    void secondDeviceForTheSameMobileReusesTheCustomerAndTakesTheNewName() {
        handovers.checkout(checkoutRequest(1L, "checkout-key-1"), STAFF_A);
        CheckoutRequest renamed = checkoutRequest(2L, "checkout-key-2");
        renamed.setCustomerName("  新名字  ");

        CommandResult second = handovers.checkout(renamed, STAFF_A);

        assertEquals(Outcome.APPLIED, second.getOutcome());
        assertEquals(1, count("rental_customer"));
        assertEquals(1, db.queryForObject(
                "SELECT COUNT(DISTINCT customer_id) FROM rental_offline_handover", Integer.class));
        assertEquals("新名字", db.queryForObject("SELECT name FROM rental_customer", String.class));
    }

    @Test
    void resubmittingTheSameCheckoutKeyReplaysWithoutASecondHandover() {
        handovers.checkout(checkoutRequest(1L, "checkout-key-1"), STAFF_A);

        CommandResult replay = handovers.checkout(checkoutRequest(1L, "checkout-key-1"), STAFF_A);

        assertEquals(Outcome.REPLAYED, replay.getOutcome());
        assertEquals("已经出库，无需重复提交", replay.getMessage());
        assertEquals(1, count("rental_offline_handover"));
        assertRejected(() -> handovers.checkout(checkoutRequest(2L, "checkout-key-1"), STAFF_A),
                "请求编号已用于其他设备");
        assertEquals("AVAILABLE", deviceStatus(2L));
    }

    @Test
    void twoPhonesCheckingOutTheSameDeviceApplyOnce() throws Exception {
        List<Outcome> outcomes = race(
                () -> handovers.checkout(checkoutRequest(1L, "checkout-key-a"), STAFF_A),
                () -> handovers.checkout(checkoutRequest(1L, "checkout-key-b"), STAFF_B));

        assertEquals(List.of(Outcome.APPLIED, Outcome.DONE_BY_OTHER), outcomes);
        assertEquals(1, count("rental_offline_handover"));
        assertEquals("RENTED", deviceStatus(1L));
    }

    @Test
    void concurrentRetryOfTheSameCheckoutKeyAppliesOnce() throws Exception {
        List<Outcome> outcomes = race(
                () -> handovers.checkout(checkoutRequest(1L, "checkout-key-a"), STAFF_A),
                () -> handovers.checkout(checkoutRequest(1L, "checkout-key-a"), STAFF_A));

        assertEquals(List.of(Outcome.APPLIED, Outcome.REPLAYED), outcomes);
        assertEquals(1, count("rental_offline_handover"));
        assertEquals("RENTED", deviceStatus(1L));
    }

    @Test
    void twoPhonesCheckingInTheSameHandoverApplyOnce() throws Exception {
        Long handoverId = handovers.checkout(checkoutRequest(1L, "checkout-key-1"), STAFF_A)
                .getHandover().getId();

        List<Outcome> outcomes = race(
                () -> handovers.checkin(checkinRequest(1L, handoverId, "checkin-key-a", CheckinResult.OK), STAFF_A),
                () -> handovers.checkin(checkinRequest(1L, handoverId, "checkin-key-b", CheckinResult.PROBLEM),
                        STAFF_B));

        assertEquals(List.of(Outcome.APPLIED, Outcome.DONE_BY_OTHER), outcomes);
        assertEquals("AVAILABLE", deviceStatus(1L));
        assertEquals("RETURNED", handoverValue(handoverId, "status", String.class));
        assertEquals(STAFF_A, handoverValue(handoverId, "return_user_id", Long.class));
    }

    @Test
    void conditionalUpdatesLeaveRowsAloneUnlessTheyAreInTheExpectedState() {
        assertEquals(0, deviceMapper.updateStatusIfCurrent(1L, "RENTED", "AVAILABLE"));
        assertEquals(0, deviceMapper.updateStatusIfCurrent(1L, "MAINTENANCE", "RENTED"));
        assertEquals("AVAILABLE", deviceStatus(1L));
        assertEquals(1, deviceMapper.updateStatusIfCurrent(1L, "AVAILABLE", "RENTED"));
        assertEquals(0, deviceMapper.updateStatusIfCurrent(1L, "AVAILABLE", "RENTED"));
        assertEquals("RENTED", deviceStatus(1L));
        assertEquals("AVAILABLE", deviceStatus(2L));

        Long handoverId = handovers.checkout(checkoutRequest(2L, "checkout-key-2"), STAFF_A)
                .getHandover().getId();
        handovers.checkin(checkinRequest(2L, handoverId, "checkin-key-2", CheckinResult.OK), STAFF_A);
        assertEquals(0, handoverMapper.closeIfOut(handoverId, RentalOfflineHandoverStatusEnum.MAINTENANCE,
                "checkin-key-3", STAFF_B, NOW.plusHours(1), null));
        assertEquals("RETURNED", handoverValue(handoverId, "status", String.class));
        assertEquals(STAFF_A, handoverValue(handoverId, "return_user_id", Long.class));

        Long tripId = carryTrips.current(STAFF_A).getId();
        assertEquals(1, tripMapper.closeIfOpen(tripId, NOW.plusHours(1)));
        assertEquals(0, tripMapper.closeIfOpen(tripId, NOW.plusHours(2)));
        assertEquals(NOW.plusHours(1), carryTrips.get(tripId).getClosedAt());
    }

    @Test
    void checkinReturnsTheDeviceToStockSoItCanGoOutAgain() {
        Long handoverId = handovers.checkout(checkoutRequest(1L, "checkout-key-1"), STAFF_A)
                .getHandover().getId();
        clock.set(NOW.plusHours(5));

        CommandResult result = handovers.checkin(
                checkinRequest(1L, handoverId, "checkin-key-1", CheckinResult.OK), STAFF_B);

        assertEquals(Outcome.APPLIED, result.getOutcome());
        assertEquals("已入库，可再租", result.getMessage());
        assertEquals("AVAILABLE", deviceStatus(1L));
        assertEquals("RETURNED", handoverValue(handoverId, "status", String.class));
        assertNull(handoverValue(handoverId, "open_device_id", Long.class));
        assertEquals(STAFF_B, handoverValue(handoverId, "return_user_id", Long.class));
        assertEquals(NOW.plusHours(5), handoverValue(handoverId, "return_time", LocalDateTime.class));
        assertEquals("员工" + STAFF_B, result.getHandover().getReturnUserName());

        assertEquals(Outcome.REPLAYED, handovers.checkin(
                checkinRequest(1L, handoverId, "checkin-key-1", CheckinResult.OK), STAFF_B).getOutcome());
        CommandResult late = handovers.checkin(
                checkinRequest(1L, handoverId, "checkin-key-2", CheckinResult.PROBLEM), STAFF_A);
        assertEquals(Outcome.DONE_BY_OTHER, late.getOutcome());
        assertEquals("刚被别人办理入库：已入库", late.getMessage());
        assertEquals("AVAILABLE", deviceStatus(1L));

        assertEquals(RentalOfflineScanDecision.Action.CHECKOUT, handovers.getDeviceView(1L).getAction());
        assertEquals(Outcome.APPLIED,
                handovers.checkout(checkoutRequest(1L, "checkout-key-2"), STAFF_A).getOutcome());
        assertEquals(2, count("rental_offline_handover"));
    }

    @Test
    void reportingAProblemSendsTheDeviceToMaintenanceAndBlocksTheNextCheckout() {
        Long handoverId = handovers.checkout(checkoutRequest(1L, "checkout-key-1"), STAFF_A)
                .getHandover().getId();
        CheckinRequest problem = checkinRequest(1L, handoverId, "checkin-key-1", CheckinResult.PROBLEM);
        problem.setNote(" 镜头进灰 ");

        CommandResult result = handovers.checkin(problem, STAFF_A);

        assertEquals(Outcome.APPLIED, result.getOutcome());
        assertEquals("已转维修", result.getMessage());
        assertEquals("MAINTENANCE", deviceStatus(1L));
        assertEquals("MAINTENANCE", handoverValue(handoverId, "status", String.class));
        assertNull(handoverValue(handoverId, "open_device_id", Long.class));
        assertEquals("镜头进灰", handoverValue(handoverId, "return_note", String.class));

        CommandResult late = handovers.checkin(
                checkinRequest(1L, handoverId, "checkin-key-2", CheckinResult.OK), STAFF_B);
        assertEquals(Outcome.DONE_BY_OTHER, late.getOutcome());
        assertEquals("刚被别人转维修", late.getMessage());
        assertEquals("MAINTENANCE", deviceStatus(1L));

        DeviceView view = handovers.getDeviceView(1L);
        assertEquals(RentalOfflineScanDecision.Action.RESTORE, view.getAction());
        assertTrue(view.getMessage().startsWith("维修中"));
        assertRejected(() -> handovers.checkout(checkoutRequest(1L, "checkout-key-2"), STAFF_A), "维修中");
        assertEquals(1, count("rental_offline_handover"));
    }

    @Test
    void offlineRepairShowsWhoReportedItAndRestoringPutsTheDeviceBackInStock() {
        Long handoverId = sendToOfflineRepair(1L, STAFF_B);
        DeviceView view = handovers.getDeviceView(1L);
        Repair repair = view.getRepair();

        assertEquals(RentalOfflineScanDecision.Action.RESTORE, view.getAction());
        assertEquals("维修中：线下入库时报了问题，修好后可恢复可租", view.getMessage());
        assertNull(view.getHandover());
        assertEquals(handoverId, repair.getHandoverId());
        assertEquals("员工" + STAFF_B, repair.getReportedByName());
        assertEquals(NOW, repair.getReportedAt());
        assertEquals("镜头进灰", repair.getNote());

        clock.set(NOW.plusHours(2));
        CommandResult restored = handovers.restore(restoreRequest(1L, handoverId, "restore-key-1"), STAFF_A);

        assertEquals(Outcome.APPLIED, restored.getOutcome());
        assertEquals("已恢复可租", restored.getMessage());
        assertEquals("AVAILABLE", restored.getDeviceStatus());
        assertEquals("员工" + STAFF_A, restored.getHandover().getRestoreUserName());
        assertEquals(NOW.plusHours(2), restored.getHandover().getRestoreTime());
        assertEquals("AVAILABLE", deviceStatus(1L));
        assertEquals("MAINTENANCE", handoverValue(handoverId, "status", String.class));
        assertEquals(STAFF_A, handoverValue(handoverId, "restore_user_id", Long.class));
        assertEquals(NOW.plusHours(2), handoverValue(handoverId, "restore_time", LocalDateTime.class));
        assertEquals(RentalOfflineScanDecision.Action.CHECKOUT, handovers.getDeviceView(1L).getAction());
        LocalDate start = TODAY.plusDays(30);
        insertOrder(60L, "OFF-0060", start, start.plusDays(3));
        assertEquals(1L, assignments.assign(new RentalDeviceAssignmentCommand(
                60L, 1L, start, start.plusDays(3), "assign-after-restore")).deviceId());
    }

    @Test
    void maintenanceFromTheOrderFlowOffersNoRestoreAndPointsToTheExistingInspection() {
        insertDevice(3L, "MAINTENANCE");
        DeviceView orderRepair = handovers.getDeviceView(3L);
        assertEquals(RentalOfflineScanDecision.Action.BLOCKED, orderRepair.getAction());
        assertEquals("维修中，请走原有复检，不能线下办理", orderRepair.getMessage());
        assertNull(orderRepair.getRepair());

        Long locked = sendToOfflineRepair(2L, STAFF_A);
        db.update("INSERT INTO rental_device_lock(tenant_id, device_id, lock_type, source_type, start_time, status)"
                + " VALUES (?, 2, 'MAINTENANCE', 'MANUAL', ?, 'ACTIVE')", TENANT_ID, NOW.minusHours(1));
        DeviceView inspected = handovers.getDeviceView(2L);
        assertEquals(RentalOfflineScanDecision.Action.BLOCKED, inspected.getAction());
        assertNull(inspected.getRepair());
        assertRejected(() -> handovers.restore(restoreRequest(2L, locked, "restore-key-2"), STAFF_A), "原有复检");
        assertEquals("MAINTENANCE", deviceStatus(2L));

        Long restored = sendToOfflineRepair(1L, STAFF_A);
        handovers.restore(restoreRequest(1L, restored, "restore-key-1"), STAFF_A);
        db.update("UPDATE rental_device SET status = 'MAINTENANCE' WHERE id = 1");
        assertEquals(RentalOfflineScanDecision.Action.BLOCKED, handovers.getDeviceView(1L).getAction());
        assertRejected(() -> handovers.restore(restoreRequest(1L, restored, "restore-key-3"), STAFF_A),
                "设备状态已变化，请重新扫码");
        assertEquals("MAINTENANCE", deviceStatus(1L));
        assertRejected(() -> handovers.restore(restoreRequest(3L, restored, "restore-key-4"), STAFF_A),
                "没有对应的线下转维修记录");
    }

    @Test
    void restoringTheSameRepairTwiceOrFromTwoPhonesAppliesOnce() throws Exception {
        Long first = sendToOfflineRepair(1L, STAFF_A);
        handovers.restore(restoreRequest(1L, first, "restore-key-1"), STAFF_A);
        CommandResult replay = handovers.restore(restoreRequest(1L, first, "restore-key-1"), STAFF_A);
        assertEquals(Outcome.REPLAYED, replay.getOutcome());
        assertEquals("已经恢复，无需重复提交", replay.getMessage());

        Long second = sendToOfflineRepair(2L, STAFF_A);
        List<Outcome> outcomes = race(
                () -> handovers.restore(restoreRequest(2L, second, "restore-key-a"), STAFF_A),
                () -> handovers.restore(restoreRequest(2L, second, "restore-key-b"), STAFF_B));

        assertEquals(List.of(Outcome.APPLIED, Outcome.DONE_BY_OTHER), outcomes);
        assertEquals("AVAILABLE", deviceStatus(2L));
        assertEquals(STAFF_A, handoverValue(second, "restore_user_id", Long.class));
        CommandResult late = handovers.restore(restoreRequest(2L, second, "restore-key-c"), STAFF_B);
        assertEquals(Outcome.DONE_BY_OTHER, late.getOutcome());
        assertTrue(late.getMessage().startsWith("已经恢复"));
    }

    @Test
    void staleCheckinOrRestoreAfterTheDeviceMovedOnIsRejectedInsteadOfReportedAsDone() {
        Long returned = handovers.checkout(checkoutRequest(1L, "checkout-key-1"), STAFF_A).getHandover().getId();
        handovers.checkin(checkinRequest(1L, returned, "checkin-key-1", CheckinResult.OK), STAFF_A);
        handovers.checkout(checkoutRequest(1L, "checkout-key-2"), STAFF_B);

        CheckinRequest stale = checkinRequest(1L, returned, "checkin-key-2", CheckinResult.OK);
        assertRejected(() -> handovers.checkin(stale, STAFF_A), "设备状态已变化，请重新扫码");
        assertEquals("RENTED", deviceStatus(1L));

        Long repaired = sendToOfflineRepair(2L, STAFF_A);
        handovers.restore(restoreRequest(2L, repaired, "restore-key-1"), STAFF_A);
        assertRejected(() -> handovers.checkin(checkinRequest(2L, repaired, "checkin-key-3", CheckinResult.PROBLEM),
                STAFF_B), "设备状态已变化，请重新扫码");
        handovers.checkout(checkoutRequest(2L, "checkout-key-3"), STAFF_B);
        assertRejected(() -> handovers.restore(restoreRequest(2L, repaired, "restore-key-2"), STAFF_B),
                "设备状态已变化，请重新扫码");
        assertEquals("RENTED", deviceStatus(2L));
    }

    @Test
    void restoreUpdatesOnlyTouchRowsStillInRepair() {
        Long inRepair = sendToOfflineRepair(1L, STAFF_A);
        Long returned = handovers.checkout(checkoutRequest(2L, "checkout-key-2"), STAFF_A).getHandover().getId();
        handovers.checkin(checkinRequest(2L, returned, "checkin-key-2", CheckinResult.OK), STAFF_A);

        assertEquals(0, deviceMapper.updateStatusIfCurrent(2L, "MAINTENANCE", "AVAILABLE"));
        assertEquals("AVAILABLE", deviceStatus(2L));
        assertEquals(0, handoverMapper.restoreIfInRepair(returned, "restore-key-0", STAFF_B, NOW));
        assertNull(handoverValue(returned, "restore_time", LocalDateTime.class));
        assertEquals(1, handoverMapper.restoreIfInRepair(inRepair, "restore-key-1", STAFF_A, NOW));
        assertEquals(0, handoverMapper.restoreIfInRepair(inRepair, "restore-key-2", STAFF_B, NOW.plusHours(1)));
        assertEquals(STAFF_A, handoverValue(inRepair, "restore_user_id", Long.class));
        assertEquals("restore-key-1", handoverValue(inRepair, "restore_request_key", String.class));
    }

    @Test
    void deviceOccupiedByAnAssignedOrderCannotGoOutOffline() {
        insertOrder(7L, "OFF-0007", TODAY.minusDays(1), TODAY.plusDays(3));
        insertAssignment(7L, 7L, 1L, "ASSIGNED", TODAY.minusDays(1), TODAY.plusDays(3));

        DeviceView view = handovers.getDeviceView(1L);

        assertEquals("AVAILABLE", view.getDeviceStatus());
        assertEquals(RentalOfflineScanDecision.Action.BLOCKED, view.getAction());
        assertEquals(RentalOfflineScanDecision.BlockReason.ORDER_OCCUPIED, view.getBlockReason());
        assertEquals(1, view.getOrders().size());
        assertEquals("OFF-0007", view.getOrders().get(0).getOrderNo());
        assertEquals(TODAY.minusDays(1), view.getOrders().get(0).getOccupyStartDate());
        assertEquals(TODAY.plusDays(3), view.getOrders().get(0).getOccupyEndDateExclusive());
        ServiceException rejected = assertRejected(
                () -> handovers.checkout(checkoutRequest(1L, "checkout-key-1"), STAFF_A), "OFF-0007");
        assertTrue(rejected.getMessage().contains("2026-12-22～2026-12-25"), rejected.getMessage());
        assertEquals("AVAILABLE", deviceStatus(1L));
        assertEquals(0, count("rental_offline_handover"));
        assertEquals(0, count("rental_customer"));
    }

    @Test
    void deviceDispatchedForAnOrderIsNeverOfferedOrAcceptedForOfflineCheckin() {
        Long offlineHandoverId = handovers.checkout(checkoutRequest(2L, "checkout-key-2"), STAFF_A)
                .getHandover().getId();
        insertOrder(7L, "OFF-0007", TODAY.minusDays(1), TODAY.plusDays(3));
        insertAssignment(7L, 7L, 1L, "DISPATCHED", TODAY.minusDays(1), TODAY.plusDays(3));
        db.update("UPDATE rental_device SET status = 'RENTED' WHERE id = 1");

        DeviceView view = handovers.getDeviceView(1L);

        assertEquals(RentalOfflineScanDecision.Action.BLOCKED, view.getAction());
        assertEquals(RentalOfflineScanDecision.BlockReason.ORDER_RENTED, view.getBlockReason());
        assertEquals("这是订单 OFF-0007 的设备，请走订单回仓", view.getMessage());
        assertNull(view.getHandover());
        assertRejected(() -> handovers.checkin(
                checkinRequest(1L, offlineHandoverId, "checkin-key-1", CheckinResult.OK), STAFF_A), "线下出库记录");
        assertRejected(() -> handovers.checkout(checkoutRequest(1L, "checkout-key-1"), STAFF_A), "请走订单回仓");
        assertEquals("RENTED", deviceStatus(1L));
        assertEquals("DISPATCHED", db.queryForObject(
                "SELECT status FROM rental_device_assignment WHERE id = 7", String.class));
        assertEquals("OUT", handoverValue(offlineHandoverId, "status", String.class));
    }

    @Test
    void upcomingOrderMakesTheReturnDateMandatoryAndBoundsIt() {
        LocalDate orderStart = TODAY.plusDays(3);
        insertOrder(7L, "OFF-0007", orderStart, orderStart.plusDays(4));
        insertAssignment(7L, 7L, 1L, "ASSIGNED", orderStart, orderStart.plusDays(4));

        DeviceView view = handovers.getDeviceView(1L);

        assertEquals(RentalOfflineScanDecision.Action.CHECKOUT, view.getAction());
        assertEquals("OFF-0007", view.getUpcoming().getOrderNo());
        assertEquals(Boolean.TRUE, view.getReturnDateRequired());
        assertEquals(TODAY, view.getReturnDateMin());
        assertEquals(orderStart, view.getReturnDateMax());

        assertRejected(() -> handovers.checkout(checkoutRequest(1L, "checkout-key-1"), STAFF_A), "OFF-0007");
        CheckoutRequest tooLate = checkoutRequest(1L, "checkout-key-1");
        tooLate.setExpectedReturnDate(orderStart.plusDays(1));
        ServiceException rejected = assertRejected(() -> handovers.checkout(tooLate, STAFF_A), "OFF-0007");
        assertTrue(rejected.getMessage().contains(orderStart.toString()), rejected.getMessage());
        assertEquals("AVAILABLE", deviceStatus(1L));

        CheckoutRequest onStartDay = checkoutRequest(1L, "checkout-key-1");
        onStartDay.setExpectedReturnDate(orderStart);
        assertEquals(Outcome.APPLIED, handovers.checkout(onStartDay, STAFF_A).getOutcome());
        assertEquals("RENTED", deviceStatus(1L));
    }

    @Test
    void deviceCheckedOutOfflineIsRejectedByOrderAssignmentAndCandidatePreview() {
        Long handoverId = handovers.checkout(checkoutRequest(1L, "checkout-key-1"), STAFF_A)
                .getHandover().getId();
        LocalDate start = TODAY.plusDays(30);
        LocalDate endExclusive = TODAY.plusDays(33);
        insertOrder(50L, "OFF-0050", start, endExclusive);

        RentalDeviceAssignmentException rejected = assertThrows(RentalDeviceAssignmentException.class,
                () -> assignments.assign(new RentalDeviceAssignmentCommand(
                        50L, 1L, start, endExclusive, "assign-while-offline-out")));

        assertEquals(RentalDeviceAssignmentException.Code.DEVICE_NOT_ASSIGNABLE, rejected.getCode());
        assertEquals(0, count("rental_device_assignment"));
        assertEquals(0, count("rental_schedule"));
        Map<Long, RentalDeviceCandidateRespVO> candidates = new HashMap<>();
        allocation.previewCandidates("MODEL", start, endExclusive).getCandidates()
                .forEach(candidate -> candidates.put(candidate.getId(), candidate));
        assertEquals(Boolean.FALSE, candidates.get(1L).getEligible());
        assertTrue(candidates.get(1L).getReasonCodes().contains("DEVICE_STATUS_NOT_AVAILABLE"));
        assertEquals(Boolean.TRUE, candidates.get(2L).getEligible());

        handovers.checkin(checkinRequest(1L, handoverId, "checkin-key-1", CheckinResult.OK), STAFF_A);
        assertEquals(1L, assignments.assign(new RentalDeviceAssignmentCommand(
                50L, 1L, start, endExclusive, "assign-after-checkin")).deviceId());
    }

    @Test
    void invalidCustomerMobileOrPastReturnDateIsRejectedWithoutEchoingTheInput() {
        for (String mobile : new String[]{null, " ", "12800000000", "1380000000", "138000000001"}) {
            CheckoutRequest request = checkoutRequest(1L, "checkout-key-1");
            request.setCustomerMobile(mobile);
            ServiceException rejected = assertRejected(() -> handovers.checkout(request, STAFF_A), "客户电话格式不正确");
            if (mobile != null && !mobile.isBlank()) {
                assertFalse(rejected.getMessage().contains(mobile));
            }
        }
        CheckoutRequest pastReturn = checkoutRequest(1L, "checkout-key-1");
        pastReturn.setExpectedReturnDate(TODAY.minusDays(1));
        assertRejected(() -> handovers.checkout(pastReturn, STAFF_A), "预计归还日期不能早于今天");

        assertEquals("AVAILABLE", deviceStatus(1L));
        assertEquals(0, count("rental_offline_handover"));
        assertEquals(0, count("rental_customer"));
    }

    @Test
    void activeDeviceLocksBlockBothTheScanViewAndTheCheckoutCommand() {
        insertOrder(7L, "OFF-0007", TODAY.plusDays(1), TODAY.plusDays(4));
        db.update("INSERT INTO rental_device_lock(tenant_id, device_id, lock_type, rental_order_id,"
                        + " rental_order_item_id, source_type, start_time, planned_end_time, status)"
                        + " VALUES (?, 1, 'ORDER_HOLD', 7, 7, 'MANUAL', ?, '2099-01-01 00:00:00', 'ACTIVE')",
                TENANT_ID, NOW.minusHours(1));
        db.update("INSERT INTO rental_device_lock(tenant_id, device_id, lock_type, source_type, start_time, status)"
                + " VALUES (?, 2, 'MANUAL_HOLD', 'MANUAL', ?, 'ACTIVE')", TENANT_ID, NOW.minusHours(1));

        DeviceView held = handovers.getDeviceView(1L);
        assertEquals(RentalOfflineScanDecision.BlockReason.ORDER_OCCUPIED, held.getBlockReason());
        assertEquals("OFF-0007", held.getOrders().get(0).getOrderNo());
        assertRejected(() -> handovers.checkout(checkoutRequest(1L, "checkout-key-1"), STAFF_A), "OFF-0007");

        assertEquals(RentalOfflineScanDecision.BlockReason.MANUAL_HOLD,
                handovers.getDeviceView(2L).getBlockReason());
        assertRejected(() -> handovers.checkout(checkoutRequest(2L, "checkout-key-2"), STAFF_A), "人工锁定中");
        assertEquals(0, count("rental_offline_handover"));
    }

    @Test
    void carryTripKeepsOneLinePerDeviceAndLeavesDeviceStatusAlone() {
        CarryTrip trip = carryTrips.current(STAFF_A);
        assertEquals(trip.getId(), carryTrips.current(STAFF_A).getId());
        assertEquals("OPEN", trip.getStatus());
        assertEquals(STAFF_A, trip.getOwnerUserId());
        assertEquals("员工" + STAFF_A, trip.getOwnerName());
        assertEquals(NOW, trip.getStartedAt());

        carryTrips.addLine(trip.getId(), 1L, STAFF_A);
        carryTrips.addLine(trip.getId(), 1L, STAFF_A);
        CarryTripLine second = carryTrips.addLine(trip.getId(), 2L, STAFF_A);
        assertEquals("TEST-2", second.getDeviceNo());
        assertEquals(Delivery.NOT_DELIVERED, second.getDelivery());
        assertEquals(List.of(2L, 1L), deviceIds(carryTrips.get(trip.getId())));

        carryTrips.removeLine(trip.getId(), 1L, STAFF_A);
        carryTrips.removeLine(trip.getId(), 1L, STAFF_A);
        assertEquals(List.of(2L), deviceIds(carryTrips.get(trip.getId())));

        carryTrips.addLine(trip.getId(), 1L, STAFF_A);
        CarryTrip restored = carryTrips.get(trip.getId());
        assertEquals(List.of(2L, 1L), deviceIds(restored));
        assertEquals(2, restored.getDeviceCount());
        assertEquals(2, count("rental_carry_trip_line"));
        assertEquals("AVAILABLE", deviceStatus(1L));
        assertEquals("AVAILABLE", deviceStatus(2L));
    }

    @Test
    void deliveryShowsOnTheOwnersTripAndAsDeliveredByOtherElsewhere() {
        CarryTrip tripA = carryTrips.current(STAFF_A);
        CarryTrip tripB = carryTrips.current(STAFF_B);
        assertNotEquals(tripA.getId(), tripB.getId());
        carryTrips.addLine(tripA.getId(), 1L, STAFF_A);
        carryTrips.addLine(tripB.getId(), 1L, STAFF_B);
        carryTrips.addLine(tripB.getId(), 2L, STAFF_B);
        clock.set(NOW.plusMinutes(30));

        handovers.checkout(checkoutRequest(1L, "checkout-key-1"), STAFF_A);
        CarryTripLine rescanned = carryTrips.addLine(tripA.getId(), 1L, STAFF_A);

        assertEquals(Delivery.DELIVERED, rescanned.getDelivery());
        CarryTrip a = carryTrips.get(tripA.getId());
        assertEquals(1, a.getLines().size());
        assertEquals(Delivery.DELIVERED, line(a, 1L).getDelivery());
        assertEquals("员工" + STAFF_A, line(a, 1L).getDeliveredByName());
        assertEquals(NOW.plusMinutes(30), line(a, 1L).getDeliveredAt());
        assertEquals("RENTED", line(a, 1L).getDeviceStatus());
        assertEquals(1, a.getDeliveredCount());
        CarryTrip b = carryTrips.get(tripB.getId());
        assertEquals(Delivery.DELIVERED_BY_OTHER, line(b, 1L).getDelivery());
        assertEquals("员工" + STAFF_A, line(b, 1L).getDeliveredByName());
        assertEquals(Delivery.NOT_DELIVERED, line(b, 2L).getDelivery());
        assertEquals(2, b.getDeviceCount());
        assertEquals(0, b.getDeliveredCount());
        assertEquals(1, b.getDeliveredByOtherCount());

        PageResult<CarryTripSummary> everyone = carryTrips.page(TODAY, null, new PageParam());
        assertEquals(List.of(tripB.getId(), tripA.getId()),
                everyone.getList().stream().map(CarryTripSummary::getId).toList());
        PageResult<CarryTripSummary> onlyA = carryTrips.page(TODAY, STAFF_A, new PageParam());
        assertEquals(1, onlyA.getList().size());
        assertEquals(1, onlyA.getList().get(0).getDeviceCount());
        assertEquals(1, onlyA.getList().get(0).getDeliveredCount());
        assertTrue(carryTrips.page(TODAY.minusDays(1), null, new PageParam()).getList().isEmpty());

        String json = JsonUtils.toJsonString(List.of(a, b)) + JsonUtils.toJsonString(everyone);
        assertFalse(json.contains(MOBILE));
        assertFalse(json.contains(MASKED_MOBILE));
        assertFalse(JsonUtils.toJsonString(everyone).contains("\"lines\""));
    }

    @Test
    void deliveryOnlyCountsHandoversInsideTheTripWindow() {
        Long earlier = handovers.checkout(checkoutRequest(1L, "checkout-key-0"), STAFF_B).getHandover().getId();
        handovers.checkin(checkinRequest(1L, earlier, "checkin-key-0", CheckinResult.OK), STAFF_B);
        clock.set(NOW.plusHours(1));
        CarryTrip trip = carryTrips.current(STAFF_A);
        carryTrips.addLine(trip.getId(), 1L, STAFF_A);
        assertEquals(Delivery.NOT_DELIVERED, line(carryTrips.get(trip.getId()), 1L).getDelivery());

        clock.set(NOW.plusHours(2));
        CarryTrip closed = carryTrips.close(trip.getId(), STAFF_A);
        assertEquals("CLOSED", closed.getStatus());
        assertEquals(NOW.plusHours(2), closed.getClosedAt());
        clock.set(NOW.plusHours(3));
        handovers.checkout(checkoutRequest(1L, "checkout-key-1"), STAFF_A);

        assertEquals(Delivery.NOT_DELIVERED, line(carryTrips.get(trip.getId()), 1L).getDelivery());
        assertNotEquals(trip.getId(), carryTrips.current(STAFF_A).getId());
    }

    @Test
    void onlyTheOwnerCanChangeATripAndOnlyWhileItIsOpen() {
        CarryTrip trip = carryTrips.current(STAFF_A);

        assertRejected(() -> carryTrips.addLine(trip.getId(), 1L, STAFF_B), "只能操作自己的清单");
        assertRejected(() -> carryTrips.removeLine(trip.getId(), 1L, STAFF_B), "只能操作自己的清单");
        assertRejected(() -> carryTrips.close(trip.getId(), STAFF_B), "只能操作自己的清单");
        assertThrows(ServiceException.class, () -> carryTrips.addLine(trip.getId(), 999L, STAFF_A));
        assertRejected(() -> carryTrips.get(999L), "清单不存在");

        carryTrips.close(trip.getId(), STAFF_A);
        assertEquals("CLOSED", carryTrips.close(trip.getId(), STAFF_A).getStatus());
        assertNull(db.queryForObject("SELECT open_owner_id FROM rental_carry_trip WHERE id = ?",
                Long.class, trip.getId()));
        assertRejected(() -> carryTrips.addLine(trip.getId(), 1L, STAFF_A), "清单已结束");
        assertRejected(() -> carryTrips.removeLine(trip.getId(), 1L, STAFF_A), "清单已结束");
        assertEquals(0, count("rental_carry_trip_line"));
    }

    @Test
    void concurrentCurrentCallsShareOneOpenTrip() throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        Callable<Long> open = asSignedInStaff(() -> {
            start.await(5, TimeUnit.SECONDS);
            return carryTrips.current(STAFF_A).getId();
        });
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Long> first = pool.submit(open);
            Future<Long> second = pool.submit(open);

            assertEquals(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS));
            assertEquals(1, count("rental_carry_trip"));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void tripWithOneHundredDevicesReadsBackInScanOrder() {
        CarryTrip trip = carryTrips.current(STAFF_A);
        for (long deviceId = 100; deviceId < 200; deviceId++) {
            insertDevice(deviceId, "AVAILABLE");
            carryTrips.addLine(trip.getId(), deviceId, STAFF_A);
        }

        CarryTrip loaded = carryTrips.get(trip.getId());

        assertEquals(100, loaded.getLines().size());
        assertEquals(100, loaded.getDeviceCount());
        assertEquals(199L, loaded.getLines().get(0).getDeviceId());
        assertEquals(100L, loaded.getLines().get(99).getDeviceId());
        assertTrue(loaded.getLines().stream().allMatch(line -> line.getDeviceNo() != null
                && line.getDelivery() == Delivery.NOT_DELIVERED));
        assertEquals(100, carryTrips.page(TODAY, STAFF_A, new PageParam()).getList().get(0).getDeviceCount());
    }

    @Test
    void aConcertCountsEachDeviceOnceAcrossStaffAndMergesNamesIgnoringCaseAndSpaces() {
        insertDevice(3L, "AVAILABLE");
        tripWithConcert(STAFF_A, "Jay  Chou 晚场", 1L, 2L);
        tripWithConcert(STAFF_B, " jay chou　晚场 ", 1L, 3L);

        ConcertSummary show = onlyShow(concerts.page(null, new PageParam()));
        assertEquals(SHOW_DAY, show.getConcertDate());
        assertEquals("Jay Chou 晚场", show.getConcertName());
        assertEquals(3, show.getMachineCount());
        assertEquals(0, show.getStandCount());
        assertEquals(2, show.getStaffCount());

        ConcertDetail detail = concerts.detail(SHOW_DAY, "JAY CHOU 晚场");
        assertEquals(3, detail.getMachineCount());
        assertEquals(List.of(2, 2), detail.getStaff().stream().map(ConcertStaff::getMachineCount).toList());
        assertEquals(3, detail.getDevices().size());
        ConcertDevice shared = detail.getDevices().stream().filter(d -> d.getDeviceId() == 1L).findFirst().orElseThrow();
        assertEquals(List.of("员工" + STAFF_A, "员工" + STAFF_B), shared.getCarriers());
        assertEquals(List.of(3), detail.getModels().stream().map(ConcertModel::getCount).toList());
    }

    @Test
    void standsAndDevicesWithoutAModelAreCountedSeparatelyWithoutLosingAny() {
        insertCatalogDevice(10L, "STAND", "支架");
        insertCatalogDevice(11L, "PHONE", "X300P");
        insertCatalogDevice(12L, "DJI", null);
        insertCatalogDevice(13L, "DJI", "A6");
        tripWithConcert(STAFF_A, "测试歌手", 10L, 11L, 12L, 13L);
        db.update("UPDATE rental_device SET deleted = 1 WHERE id = 13");

        ConcertDetail detail = concerts.detail(SHOW_DAY, "测试歌手");

        assertEquals(3, detail.getMachineCount());
        assertEquals(1, detail.getStandCount());
        Map<String, Integer> byModel = new HashMap<>();
        detail.getModels().forEach(m -> byModel.put((m.getStand() ? "stand:" : "") + m.getModelCode(), m.getCount()));
        assertEquals(Map.of("X300P", 1, "null", 2, "stand:支架", 1), byModel);
        assertEquals(detail.getMachineCount() + detail.getStandCount(),
                detail.getModels().stream().mapToInt(ConcertModel::getCount).sum());
        ConcertDevice missing = detail.getDevices().stream().filter(d -> d.getDeviceId() == 13L).findFirst().orElseThrow();
        assertNull(missing.getDeviceNo());
        assertNull(missing.getModelCode());
        assertEquals(List.of(3), detail.getStaff().stream().map(ConcertStaff::getMachineCount).toList());
        assertEquals(List.of(1), detail.getStaff().stream().map(ConcertStaff::getStandCount).toList());
    }

    @Test
    void theShowDateIsIndependentOfWhenTheTripStartedAndClosed() {
        clock.set(TODAY.atTime(22, 0));
        CarryTrip trip = carryTrips.current(STAFF_A);
        carryTrips.addLine(trip.getId(), 1L, STAFF_A);
        carryTrips.setConcert(trip.getId(), concert(SHOW_DAY, "跨零点"), STAFF_A);
        clock.set(SHOW_DAY.plusDays(1).atTime(1, 0));
        carryTrips.close(trip.getId(), STAFF_A);

        assertEquals(List.of(trip.getId()), carryTrips.page(TODAY, null, new PageParam()).getList().stream()
                .map(CarryTripSummary::getId).toList());
        assertEquals("跨零点", onlyShow(concerts.page(SHOW_DAY, new PageParam())).getConcertName());
        assertEquals(0, concerts.page(TODAY, new PageParam()).getTotal());
        assertEquals(0, concerts.page(SHOW_DAY.plusDays(1), new PageParam()).getTotal());
    }

    @Test
    void aClosedTripCanStillBeGivenAConcertAndOtherTripCommandsNeverClearIt() {
        CarryTrip open = carryTrips.current(STAFF_A);
        carryTrips.setConcert(open.getId(), concert(SHOW_DAY, "保留"), STAFF_A);
        carryTrips.addLine(open.getId(), 1L, STAFF_A);
        carryTrips.addLine(open.getId(), 2L, STAFF_A);
        carryTrips.removeLine(open.getId(), 2L, STAFF_A);
        CarryTrip closed = carryTrips.close(open.getId(), STAFF_A);
        assertEquals("保留", closed.getConcertName());
        assertEquals(SHOW_DAY, closed.getConcertDate());
        assertEquals("保留", carryTrips.get(open.getId()).getConcertName());

        CarryTrip later = carryTrips.setConcert(open.getId(), concert(SHOW_DAY.plusDays(1), "补选"), STAFF_A);
        assertEquals("CLOSED", later.getStatus());
        assertEquals("补选", later.getConcertName());
        assertEquals(SHOW_DAY.plusDays(1), later.getConcertDate());
        assertEquals("补选", carryTrips.page(TODAY, STAFF_A, new PageParam()).getList().stream()
                .filter(t -> t.getId().equals(open.getId())).findFirst().orElseThrow().getConcertName());
    }

    @Test
    void onlyTheOwnerCanSetAConcertAndDateAndNameGoTogether() {
        Long tripId = carryTrips.current(STAFF_A).getId();

        assertRejected(() -> carryTrips.setConcert(tripId, concert(SHOW_DAY, "别人的"), STAFF_B), "只能操作自己的清单");
        assertRejected(() -> carryTrips.setConcert(tripId, concert(SHOW_DAY, null), STAFF_A), "要一起填");
        assertRejected(() -> carryTrips.setConcert(tripId, concert(SHOW_DAY, " 　 "), STAFF_A), "要一起填");
        assertRejected(() -> carryTrips.setConcert(tripId, concert(null, "只有名称"), STAFF_A), "要一起填");
        assertRejected(() -> carryTrips.setConcert(tripId, concert(SHOW_DAY, "长".repeat(65)), STAFF_A), "最多 64 个字");
        assertNull(carryTrips.get(tripId).getConcertName());

        assertEquals("长".repeat(64),
                carryTrips.setConcert(tripId, concert(SHOW_DAY, "长".repeat(64)), STAFF_A).getConcertName());
        CarryTrip cleared = carryTrips.setConcert(tripId, concert(null, "  "), STAFF_A);
        assertNull(cleared.getConcertDate());
        assertNull(cleared.getConcertName());
    }

    @Test
    void settingAConcertWhileTheTripClosesKeepsBothChanges() throws Exception {
        Long tripId = carryTrips.current(STAFF_A).getId();
        carryTrips.addLine(tripId, 1L, STAFF_A);
        CyclicBarrier start = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<CarryTrip> close = pool.submit(asSignedInStaff(() -> {
                start.await(5, TimeUnit.SECONDS);
                return carryTrips.close(tripId, STAFF_A);
            }));
            Future<CarryTrip> setConcert = pool.submit(asSignedInStaff(() -> {
                start.await(5, TimeUnit.SECONDS);
                return carryTrips.setConcert(tripId, concert(SHOW_DAY, "同时"), STAFF_A);
            }));
            close.get(15, TimeUnit.SECONDS);
            setConcert.get(15, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        CarryTrip trip = carryTrips.get(tripId);
        assertEquals("CLOSED", trip.getStatus());
        assertNotNull(trip.getClosedAt());
        assertEquals("同时", trip.getConcertName());
    }

    @Test
    void aShowStaysCompleteBeyondOnePageOfTripsAndShowsArePagedThemselves() {
        for (long deviceId = 100; deviceId < 155; deviceId++) {
            insertDevice(deviceId, "AVAILABLE");
            Long tripId = tripWithConcert(STAFF_A, "大场", deviceId);
            carryTrips.close(tripId, STAFF_A);
        }

        assertEquals(55, onlyShow(concerts.page(SHOW_DAY, new PageParam())).getMachineCount());
        ConcertDetail detail = concerts.detail(SHOW_DAY, "大场");
        assertEquals(55, detail.getMachineCount());
        assertEquals(55, detail.getDevices().size());
        assertEquals(1, detail.getStaffCount());

        tripWithConcert(STAFF_B, "早一天", 1L);
        carryTrips.setConcert(carryTrips.current(STAFF_B).getId(), concert(TODAY, "早一天"), STAFF_B);
        Long third = carryTrips.current(STAFF_A).getId();
        carryTrips.addLine(third, 2L, STAFF_A);
        carryTrips.setConcert(third, concert(SHOW_DAY, "第二场"), STAFF_A);
        PageParam firstPage = new PageParam();
        firstPage.setPageSize(2);
        PageResult<ConcertSummary> page = concerts.page(null, firstPage);
        assertEquals(3, page.getTotal());
        assertEquals(List.of("大场", "第二场"), page.getList().stream().map(ConcertSummary::getConcertName).toList());
        PageParam secondPage = new PageParam();
        secondPage.setPageNo(2);
        secondPage.setPageSize(2);
        assertEquals(List.of("早一天"),
                concerts.page(null, secondPage).getList().stream().map(ConcertSummary::getConcertName).toList());
    }

    @Test
    void anotherTenantsTripsNeverShowUp() {
        tripWithConcert(STAFF_A, "共享名称", 1L);
        TenantContextHolder.setTenantId(TENANT_ID + 1);
        db.update("INSERT INTO rental_device(id, tenant_id, device_no, equipment_model_code, status, warehouse_code,"
                + " enabled) VALUES (900, ?, 'OTHER-900', 'MODEL', 'AVAILABLE', 'A', 1)", TENANT_ID + 1);
        Long otherTrip = carryTrips.current(STAFF_A).getId();
        carryTrips.addLine(otherTrip, 900L, STAFF_A);
        carryTrips.setConcert(otherTrip, concert(SHOW_DAY, "共享名称"), STAFF_A);
        assertEquals(1, onlyShow(concerts.page(SHOW_DAY, new PageParam())).getMachineCount());
        TenantContextHolder.setTenantId(TENANT_ID);

        ConcertDetail mine = concerts.detail(SHOW_DAY, "共享名称");
        assertEquals(1, mine.getMachineCount());
        assertEquals(List.of(1L), mine.getDevices().stream().map(ConcertDevice::getDeviceId).toList());
    }

    @Test
    void aShowWithoutDevicesDisappears() {
        Long emptied = tripWithConcert(STAFF_A, "会消失", 1L);
        tripWithConcert(STAFF_B, "改走", 2L);
        assertEquals(2, concerts.page(SHOW_DAY, new PageParam()).getTotal());

        carryTrips.removeLine(emptied, 1L, STAFF_A);
        carryTrips.setConcert(carryTrips.current(STAFF_B).getId(), concert(SHOW_DAY, "新的一场"), STAFF_B);

        assertEquals(List.of("新的一场"), concerts.page(SHOW_DAY, new PageParam()).getList().stream()
                .map(ConcertSummary::getConcertName).toList());
        assertRejected(() -> concerts.detail(SHOW_DAY, "会消失"), "没有这场演出");
        assertRejected(() -> concerts.detail(SHOW_DAY, "改走"), "没有这场演出");
    }

    private List<Outcome> race(Callable<CommandResult> leader, Callable<CommandResult> follower) throws Exception {
        assertTrue(AopUtils.isAopProxy(handovers), "commands must run through the Spring transaction proxy");
        ExecutorService pool = Executors.newFixedThreadPool(2);
        pause.arm();
        try {
            Future<CommandResult> first = pool.submit(asSignedInStaff(leader));
            assertTrue(pause.awaitPaused(5, TimeUnit.SECONDS),
                    "the first command never reached its conditional device status update");
            Future<CommandResult> second = pool.submit(asSignedInStaff(follower));
            awaitTransactionWaitingOnDeviceRow();
            pause.release();
            return List.of(first.get(15, TimeUnit.SECONDS).getOutcome(),
                    second.get(15, TimeUnit.SECONDS).getOutcome());
        } finally {
            pause.release();
            pool.shutdownNow();
        }
    }

    private void awaitTransactionWaitingOnDeviceRow() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            Integer waiting = db.queryForObject("SELECT COUNT(*) FROM performance_schema.data_locks"
                    + " WHERE OBJECT_SCHEMA = DATABASE() AND OBJECT_NAME = 'rental_device'"
                    + " AND LOCK_STATUS = 'WAITING'", Integer.class);
            if (waiting != null && waiting > 0) {
                return;
            }
            Thread.sleep(20);
        }
        fail("the second command never waited on the device row held by the first");
    }

    private static <T> Callable<T> asSignedInStaff(Callable<T> task) {
        return () -> {
            signIn();
            try {
                return task.call();
            } finally {
                signOut();
            }
        };
    }

    private static void signIn() {
        TenantContextHolder.setTenantId(TENANT_ID);
        LoginUser staff = new LoginUser();
        staff.setId(STAFF_A);
        staff.setUserType(UserTypeEnum.ADMIN.getValue());
        staff.setTenantId(TENANT_ID);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(staff, null, List.of()));
    }

    private static void signOut() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
    }

    private void migrateRollBackAndMigrateAgain() throws Exception {
        Path serverRoot = Path.of("").toAbsolutePath();
        while (serverRoot != null && !Files.exists(serverRoot.resolve(MIGRATION))) {
            serverRoot = serverRoot.getParent();
        }
        assertNotNull(serverRoot, "migration script not found above the working directory");
        try (Connection connection = dataSource.getConnection()) {
            runScript(connection, new ClassPathResource("sql/staff-workflow-mysql-fixture.sql"));
            runScript(connection, new ClassPathResource("sql/offline-handover-mysql-fixture.sql"));
            runScript(connection, new FileSystemResource(serverRoot.resolve(ROLLBACK)));
            runScript(connection, new FileSystemResource(serverRoot.resolve(MIGRATION)));
            runScript(connection, new FileSystemResource(serverRoot.resolve(RESTORE_MIGRATION)));
            runScript(connection, new FileSystemResource(serverRoot.resolve(RESTORE_MIGRATION)));
            runScript(connection, new FileSystemResource(serverRoot.resolve(CONCERT_MIGRATION)));
            runScript(connection, new FileSystemResource(serverRoot.resolve(CONCERT_MIGRATION)));
            assertEquals(3, offlineTableCount());
            assertEquals(3, restoreColumnCount());
            assertEquals(2, concertColumnCount());
            runScript(connection, new FileSystemResource(serverRoot.resolve(CONCERT_ROLLBACK)));
            assertEquals(0, concertColumnCount());
            runScript(connection, new FileSystemResource(serverRoot.resolve(RESTORE_ROLLBACK)));
            assertEquals(0, restoreColumnCount());
            runScript(connection, new FileSystemResource(serverRoot.resolve(ROLLBACK)));
            assertEquals(0, offlineTableCount());
            runScript(connection, new FileSystemResource(serverRoot.resolve(MIGRATION)));
            runScript(connection, new FileSystemResource(serverRoot.resolve(RESTORE_MIGRATION)));
            runScript(connection, new FileSystemResource(serverRoot.resolve(CONCERT_MIGRATION)));
            assertEquals(3, offlineTableCount());
            assertEquals(3, restoreColumnCount());
            assertEquals(2, concertColumnCount());
        }
    }

    private static void runScript(Connection connection, Resource script) {
        ScriptUtils.executeSqlScript(connection, new EncodedResource(script, StandardCharsets.UTF_8));
    }

    private int offlineTableCount() {
        return count("information_schema.tables WHERE table_schema = DATABASE() AND table_name IN"
                + " ('rental_offline_handover', 'rental_carry_trip', 'rental_carry_trip_line')");
    }

    private int concertColumnCount() {
        return count("information_schema.columns WHERE table_schema = DATABASE()"
                + " AND table_name = 'rental_carry_trip' AND column_name IN ('concert_date', 'concert_name')");
    }

    private int restoreColumnCount() {
        return count("information_schema.columns WHERE table_schema = DATABASE()"
                + " AND table_name = 'rental_offline_handover'"
                + " AND column_name IN ('restore_request_key', 'restore_user_id', 'restore_time')");
    }

    private int count(String from) {
        return db.queryForObject("SELECT COUNT(*) FROM " + from, Integer.class);
    }

    private String deviceStatus(long deviceId) {
        return db.queryForObject("SELECT status FROM rental_device WHERE id = ?", String.class, deviceId);
    }

    private <T> T handoverValue(Long handoverId, String column, Class<T> type) {
        return db.queryForObject("SELECT " + column + " FROM rental_offline_handover WHERE id = ?",
                type, handoverId);
    }

    private void insertCatalogDevice(long id, String category, String model) {
        db.update("INSERT INTO rental_device(id, tenant_id, device_no, category_code, equipment_model_code, status,"
                + " warehouse_code, enabled) VALUES (?, ?, ?, ?, ?, 'AVAILABLE', 'A', 1)",
                id, TENANT_ID, "TEST-" + id, category, model);
    }

    private Long tripWithConcert(long owner, String concertName, long... deviceIds) {
        CarryTrip trip = carryTrips.current(owner);
        for (long deviceId : deviceIds) {
            carryTrips.addLine(trip.getId(), deviceId, owner);
        }
        carryTrips.setConcert(trip.getId(), concert(SHOW_DAY, concertName), owner);
        return trip.getId();
    }

    private static ConcertRequest concert(LocalDate date, String name) {
        ConcertRequest request = new ConcertRequest();
        request.setConcertDate(date);
        request.setConcertName(name);
        return request;
    }

    private static ConcertSummary onlyShow(PageResult<ConcertSummary> page) {
        assertEquals(1, page.getTotal());
        assertEquals(1, page.getList().size());
        return page.getList().get(0);
    }

    private void insertDevice(long id, String status) {
        db.update("INSERT INTO rental_device(id, tenant_id, device_no, equipment_model_code, status,"
                + " warehouse_code, enabled) VALUES (?, ?, ?, 'MODEL', ?, 'A', 1)", id, TENANT_ID, "TEST-" + id, status);
    }

    private void insertOrder(long id, String orderNo, LocalDate start, LocalDate endExclusive) {
        db.update("INSERT INTO rental_order(id, tenant_id, order_no, source_type, status, preparation_status,"
                        + " billable_start_date, billable_end_date, occupy_start_date, occupy_end_date_exclusive)"
                        + " VALUES (?, ?, ?, 'OFFLINE', 'PENDING_ALLOCATION', 'READY', ?, ?, ?, ?)",
                id, TENANT_ID, orderNo, start, endExclusive.minusDays(1), start, endExclusive);
        db.update("INSERT INTO rental_order_item(id, tenant_id, rental_order_id, equipment_model_code, quantity,"
                        + " quantity_source, billable_start_date, billable_end_date, occupy_start_date,"
                        + " occupy_end_date_exclusive) VALUES (?, ?, ?, 'MODEL', 1, 'CONFIRMED', ?, ?, ?, ?)",
                id, TENANT_ID, id, start, endExclusive.minusDays(1), start, endExclusive);
    }

    private void insertAssignment(long id, long orderId, long deviceId, String status,
                                  LocalDate start, LocalDate endExclusive) {
        db.update("INSERT INTO rental_schedule(id, tenant_id, device_id, rental_order_id, rental_order_item_id,"
                        + " schedule_type, status, occupy_start_date, occupy_end_date_exclusive)"
                        + " VALUES (?, ?, ?, ?, ?, 'RENTAL', 'EFFECTIVE', ?, ?)",
                id, TENANT_ID, deviceId, orderId, orderId, start, endExclusive);
        db.update("INSERT INTO rental_device_assignment(id, tenant_id, rental_order_id, rental_order_item_id,"
                        + " device_id, schedule_id, status) VALUES (?, ?, ?, ?, ?, ?, ?)",
                id, TENANT_ID, orderId, orderId, deviceId, id, status);
    }

    private static CheckoutRequest checkoutRequest(long deviceId, String requestKey) {
        CheckoutRequest request = new CheckoutRequest();
        request.setDeviceId(deviceId);
        request.setRequestKey(requestKey);
        request.setCustomerMobile(MOBILE);
        request.setCustomerName("测试客户");
        return request;
    }

    private Long sendToOfflineRepair(long deviceId, long reporter) {
        Long handoverId = handovers.checkout(checkoutRequest(deviceId, "repair-out-" + deviceId + "-" + count(
                "rental_offline_handover")), STAFF_A).getHandover().getId();
        CheckinRequest problem = checkinRequest(deviceId, handoverId, "repair-in-" + handoverId, CheckinResult.PROBLEM);
        problem.setNote("镜头进灰");
        handovers.checkin(problem, reporter);
        return handoverId;
    }

    private static RestoreRequest restoreRequest(long deviceId, Long handoverId, String requestKey) {
        RestoreRequest request = new RestoreRequest();
        request.setDeviceId(deviceId);
        request.setHandoverId(handoverId);
        request.setRequestKey(requestKey);
        return request;
    }

    private static CheckinRequest checkinRequest(long deviceId, Long handoverId, String requestKey,
                                                 CheckinResult result) {
        CheckinRequest request = new CheckinRequest();
        request.setDeviceId(deviceId);
        request.setHandoverId(handoverId);
        request.setRequestKey(requestKey);
        request.setResult(result);
        return request;
    }

    private static ServiceException assertRejected(Executable action, String expectedMessagePart) {
        ServiceException rejected = assertThrows(ServiceException.class, action);
        assertTrue(rejected.getMessage().contains(expectedMessagePart), rejected.getMessage());
        return rejected;
    }

    private static List<Long> deviceIds(CarryTrip trip) {
        return trip.getLines().stream().map(CarryTripLine::getDeviceId).toList();
    }

    private static CarryTripLine line(CarryTrip trip, long deviceId) {
        return trip.getLines().stream().filter(line -> line.getDeviceId() == deviceId).findFirst().orElseThrow();
    }

    @TestConfiguration
    static class OfflineBeans {

        @Bean
        MutableClock offlineClock() {
            return new MutableClock();
        }

        @Bean
        DeviceStatusUpdatePause deviceStatusUpdatePause() {
            return new DeviceStatusUpdatePause();
        }

        @Bean
        RentalOfflineHandoverService rentalOfflineHandoverService(
                RentalDeviceMapper deviceMapper, RentalOfflineHandoverMapper handoverMapper,
                RentalCustomerMapper customerMapper, RentalDeviceAssignmentMapper assignmentMapper,
                RentalScheduleMapper scheduleMapper, RentalOrderMapper orderMapper,
                RentalScheduleAllocationMapper allocationMapper, RentalDeviceLockService lockService,
                AdminUserApi adminUserApi, MutableClock clock) {
            return new RentalOfflineHandoverService(deviceMapper, handoverMapper, customerMapper, assignmentMapper,
                    scheduleMapper, orderMapper, allocationMapper, lockService, adminUserApi, clock);
        }

        @Bean
        RentalCarryConcertService rentalCarryConcertService(
                RentalCarryTripMapper tripMapper, RentalCarryTripLineMapper lineMapper,
                RentalDeviceMapper deviceMapper, AdminUserApi adminUserApi) {
            return new RentalCarryConcertService(tripMapper, lineMapper, deviceMapper, adminUserApi);
        }

        @Bean
        RentalCarryTripService rentalCarryTripService(
                RentalCarryTripMapper tripMapper, RentalCarryTripLineMapper lineMapper,
                RentalDeviceMapper deviceMapper, RentalOfflineHandoverMapper handoverMapper,
                AdminUserApi adminUserApi, MutableClock clock) {
            return new RentalCarryTripService(tripMapper, lineMapper, deviceMapper, handoverMapper,
                    adminUserApi, clock);
        }
    }

    static final class MutableClock extends Clock {

        private volatile Instant instant = NOW.atZone(ZONE).toInstant();

        void set(LocalDateTime businessTime) {
            instant = businessTime.atZone(ZONE).toInstant();
        }

        @Override
        public ZoneId getZone() {
            return ZONE;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    @Aspect
    static class DeviceStatusUpdatePause {

        private final AtomicBoolean armed = new AtomicBoolean();
        private volatile CountDownLatch paused = new CountDownLatch(1);
        private volatile CountDownLatch resume = new CountDownLatch(1);

        void arm() {
            paused = new CountDownLatch(1);
            resume = new CountDownLatch(1);
            armed.set(true);
        }

        boolean awaitPaused(long timeout, TimeUnit unit) throws InterruptedException {
            return paused.await(timeout, unit);
        }

        void release() {
            armed.set(false);
            resume.countDown();
        }

        @Around("bean(rentalDeviceMapper) && execution(* updateStatusIfCurrent(..))")
        Object pauseFirstStatusUpdate(ProceedingJoinPoint joinPoint) throws Throwable {
            if (armed.compareAndSet(true, false)) {
                paused.countDown();
                if (!resume.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting to release the device status update");
                }
            }
            return joinPoint.proceed();
        }
    }

}
