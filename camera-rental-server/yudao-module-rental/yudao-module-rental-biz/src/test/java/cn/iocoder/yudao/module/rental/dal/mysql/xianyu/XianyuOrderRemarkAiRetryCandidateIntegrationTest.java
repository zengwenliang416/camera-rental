package cn.iocoder.yudao.module.rental.dal.mysql.xianyu;

import cn.iocoder.yudao.framework.mybatis.core.util.MyBatisUtils;
import cn.iocoder.yudao.framework.tenant.config.TenantProperties;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.tenant.core.db.TenantDatabaseInterceptor;
import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.module.rental.dal.dataobject.xianyu.XianyuOrderDO;
import cn.iocoder.yudao.module.rental.service.SellerRemarkRentalPeriodResolver;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        classes = BaseDbUnitTest.Application.class,
        properties = {
                "spring.main.lazy-initialization=true",
                "spring.datasource.url=jdbc:h2:mem:xianyu-remark-ai-retry-candidates;MODE=MYSQL;DATABASE_TO_UPPER=false;DB_CLOSE_DELAY=-1",
                "spring.datasource.driver-class-name=org.h2.Driver",
                "spring.datasource.username=sa",
                "spring.datasource.password=",
                "spring.sql.init.mode=always",
                "spring.sql.init.schema-locations=classpath:/sql/xianyu_order_reconciliation_candidate.sql",
                "mybatis.lazy-initialization=true",
                "yudao.info.base-package=cn.iocoder.yudao.module.rental.dal.mysql"
        })
@Import(XianyuOrderRemarkAiRetryCandidateIntegrationTest.TenantLineConfig.class)
class XianyuOrderRemarkAiRetryCandidateIntegrationTest {

    private static final long TENANT_ID = 9L;
    private static final String VERSION = SellerRemarkRentalPeriodResolver.VERSION;
    private static final String REMARK = "编的备注：日期待定";
    private static final LocalDateTime ORDER_TIME = LocalDateTime.of(2026, 12, 20, 10, 0);
    private static final LocalDateTime SINCE = LocalDateTime.of(2026, 12, 22, 20, 0);
    private static final LocalDateTime NEWEST = LocalDateTime.of(2026, 12, 25, 10, 0);
    private static final LocalDateTime OLDER = LocalDateTime.of(2026, 12, 24, 9, 0);

    @Configuration
    static class TenantLineConfig {

        @Bean
        @Lazy(false)
        TenantLineInnerInterceptor tenantLineInnerInterceptor(MybatisPlusInterceptor interceptor) {
            TenantLineInnerInterceptor tenantLine = new TenantLineInnerInterceptor(
                    new TenantDatabaseInterceptor(new TenantProperties()));
            MyBatisUtils.addInterceptor(interceptor, tenantLine, 0);
            return tenantLine;
        }

    }

    @Resource
    private XianyuOrderMapper orderMapper;
    @Resource
    private DataSource dataSource;

    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT_ID);
        jdbcTemplate = new JdbcTemplate(dataSource);
        jdbcTemplate.update("DELETE FROM xianyu_order");
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    void selectsRuleResultsInTheWindowNewestFirstAcrossPagesWithoutRepeatsOrGaps() {
        insertOrder(1L, TENANT_ID, REMARK, "RULE", "PENDING", VERSION, ORDER_TIME, ORDER_TIME, NEWEST);
        insertOrder(2L, TENANT_ID, REMARK, "RULE", "FAILED", VERSION, ORDER_TIME, ORDER_TIME, NEWEST);
        insertOrder(3L, TENANT_ID, REMARK, "RULE", "PENDING", VERSION, null, ORDER_TIME, OLDER);
        insertOrder(4L, TENANT_ID, REMARK, "RULE", "PENDING", VERSION, ORDER_TIME, null, SINCE);
        insertOrder(5L, TENANT_ID, "编的备注 5", "RULE", "PENDING", VERSION, ORDER_TIME, ORDER_TIME, NEWEST);

        List<XianyuOrderDO> first = orderMapper.selectRemarkAiRetryCandidates(VERSION, SINCE, null, null, 2);
        List<XianyuOrderDO> second = nextPage(first);
        List<XianyuOrderDO> third = nextPage(second);

        assertEquals(List.of(5L, 2L), ids(first));
        assertEquals(List.of(1L, 3L), ids(second));
        assertEquals(List.of(4L), ids(third));
        assertEquals(List.of(), ids(nextPage(third)));
        assertEquals("编的备注 5", first.get(0).getSellerRemark());
        assertEquals(List.of(5L, 2L, 1L, 3L, 4L),
                ids(orderMapper.selectRemarkAiRetryCandidates(VERSION, SINCE, null, null, 100)));
    }

    @Test
    void leavesOutOrdersThatDoNotOweAnAiAnswerInTheWindow() {
        insertOrder(1L, TENANT_ID, REMARK, "RULE", "PENDING", VERSION, ORDER_TIME, ORDER_TIME, NEWEST);
        insertOrder(11L, TENANT_ID, REMARK, "RULE", "PENDING", VERSION, ORDER_TIME, ORDER_TIME,
                SINCE.minusSeconds(1));
        insertOrder(12L, TENANT_ID, REMARK, "AI", "SUCCESS", VERSION, ORDER_TIME, ORDER_TIME, NEWEST);
        insertOrder(13L, TENANT_ID, REMARK, "RULE", "SUCCESS", VERSION, ORDER_TIME, ORDER_TIME, NEWEST);
        insertOrder(14L, TENANT_ID, REMARK, "RULE", "SKIPPED", VERSION, ORDER_TIME, ORDER_TIME, NEWEST);
        insertOrder(15L, TENANT_ID, null, "RULE", "PENDING", VERSION, ORDER_TIME, ORDER_TIME, NEWEST);
        insertOrder(16L, TENANT_ID, "", "RULE", "PENDING", VERSION, ORDER_TIME, ORDER_TIME, NEWEST);
        insertOrder(17L, TENANT_ID, REMARK, "RULE", "PENDING", "SELLER_REMARK_V6", ORDER_TIME, ORDER_TIME, NEWEST);
        insertOrder(18L, 10L, REMARK, "RULE", "PENDING", VERSION, ORDER_TIME, ORDER_TIME, NEWEST);
        insertOrder(19L, TENANT_ID, REMARK, "RULE", "PENDING", VERSION, null, null, NEWEST);

        assertEquals(List.of(1L),
                ids(orderMapper.selectRemarkAiRetryCandidates(VERSION, SINCE, null, null, 100)));
    }

    private List<XianyuOrderDO> nextPage(List<XianyuOrderDO> page) {
        XianyuOrderDO last = page.get(page.size() - 1);
        return orderMapper.selectRemarkAiRetryCandidates(VERSION, SINCE, last.getSourceUpdatedAt(), last.getId(), 2);
    }

    private static List<Long> ids(List<XianyuOrderDO> rows) {
        return rows.stream().map(XianyuOrderDO::getId).toList();
    }

    private void insertOrder(Long id, Long tenantId, String sellerRemark, String parseSource, String parseStatus,
                             String parseVersion, LocalDateTime orderTime, LocalDateTime sourceCreatedAt,
                             LocalDateTime sourceUpdatedAt) {
        jdbcTemplate.update("""
                INSERT INTO xianyu_order
                    (id, tenant_id, shop_id, seller_remark, remark_parse_source, remark_parse_status,
                     remark_parse_version, order_time, source_created_at, source_updated_at, deleted)
                VALUES (?, ?, 7, ?, ?, ?, ?, ?, ?, ?, FALSE)
                """, id, tenantId, sellerRemark, parseSource, parseStatus, parseVersion,
                orderTime, sourceCreatedAt, sourceUpdatedAt);
    }

}
