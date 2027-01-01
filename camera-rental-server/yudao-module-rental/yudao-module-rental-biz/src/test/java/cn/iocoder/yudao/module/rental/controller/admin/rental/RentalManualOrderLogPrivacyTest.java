package cn.iocoder.yudao.module.rental.controller.admin.rental;

import cn.hutool.crypto.SecureUtil;
import cn.iocoder.yudao.framework.common.biz.infra.logger.dto.ApiErrorLogCreateReqDTO;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.module.rental.controller.RentalLogPrivacyHarness;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalManualOrderCreateRespVO;
import cn.iocoder.yudao.module.rental.service.rental.RentalAddressParseService;
import cn.iocoder.yudao.module.rental.service.rental.RentalManualOrderService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.stream.Stream;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.UNAUTHORIZED;
import static cn.iocoder.yudao.module.rental.controller.RentalLogPrivacyHarness.ENCRYPT_KEY;
import static cn.iocoder.yudao.module.rental.controller.RentalLogPrivacyHarness.OPERATOR_ID;
import static cn.iocoder.yudao.module.rental.controller.RentalLogPrivacyHarness.claimingToBeEncrypted;
import static cn.iocoder.yudao.module.rental.controller.RentalLogPrivacyHarness.json;
import static cn.iocoder.yudao.module.rental.controller.RentalLogPrivacyHarness.loggedIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Named.named;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

class RentalManualOrderLogPrivacyTest {

    private static final String CREATE_URL = "/admin-api/rental/order/create-manual";

    private static final String PHONE = "19900001234";
    private static final String NAME = "虚构客户甲";
    private static final String RECEIVER_PHONE = "19800004321";
    private static final String RECEIVER_NAME = "虚构收件乙";
    private static final String ADDRESS = "假想市不存在路 1 号";
    private static final String[] CUSTOMER_TEXTS = {PHONE, NAME, RECEIVER_PHONE, RECEIVER_NAME, ADDRESS};

    private static final String CUSTOMER = "{\"name\":\"" + NAME + "\",\"mobile\":\"" + PHONE + "\"}";
    private static final String ORDER = "{\"items\":[{\"modelCode\":\"A7M4\",\"quantity\":1,\"deviceIds\":[1],"
            + "\"rentAmount\":10000}],\"billableStartDate\":\"2027-01-02\",\"billableEndDate\":\"2027-01-03\","
            + "\"delivery\":{\"method\":\"ERRAND\",\"receiverName\":\"" + RECEIVER_NAME + "\",\"receiverMobile\":\""
            + RECEIVER_PHONE + "\",\"receiverAddress\":\"" + ADDRESS + "\"},\"customer\":" + CUSTOMER + "}";

    private final RentalManualOrderService orders = mock(RentalManualOrderService.class);
    private RentalLogPrivacyHarness harness;

    @BeforeEach
    void startServer() {
        harness = new RentalLogPrivacyHarness(
                new RentalOrderManualController(orders, mock(RentalAddressParseService.class)));
    }

    @AfterEach
    void stopCapturingTheServiceLog() {
        harness.stop();
    }

    static Stream<Object> unreadableOrders() {
        return Stream.of(
                named("closing brace missing", withoutClosingBrace(ORDER)),
                named("object where a number belongs", ORDER.replace("\"quantity\":1", "\"quantity\":{\"value\":1}")),
                named("text where the customer object belongs", ORDER.replace(CUSTOMER, "\"" + NAME + PHONE + "\"")),
                named("phone typed into the quantity", ORDER.replace("\"quantity\":1", "\"quantity\":" + PHONE)),
                named("phone after more text than the log column holds", withoutClosingBrace(
                        "{\"padding\":\"" + "x".repeat(10_000) + "\"," + ORDER.substring(1))));
    }

    @ParameterizedTest
    @MethodSource("unreadableOrders")
    void unreadableOrderIsLoggedWithoutCustomerData(String body) throws Exception {
        create(body).andExpect(jsonPath("$.code").value(500));

        verifyNoInteractions(orders);
        assertServerErrorCanBeTraced(HttpMessageNotReadableException.class, "AbstractJackson2HttpMessageConverter");
        assertNoCustomerDataInAnyLog();
    }

    @Test
    void lockTimeoutIsLoggedWithoutCustomerDataFromTheExceptionMessages() throws Exception {
        when(orders.createManualOrder(any())).thenThrow(new CannotAcquireLockException(
                "insert into rental_customer values ('" + NAME + "', '" + PHONE + "')",
                new SQLException("Lock wait timeout exceeded: " + ADDRESS + RECEIVER_NAME + RECEIVER_PHONE)));

        create(ORDER).andExpect(jsonPath("$.code").value(500));

        assertServerErrorCanBeTraced(CannotAcquireLockException.class, RentalOrderManualController.class.getName());
        assertThat(harness.errorLog().getExceptionRootCauseMessage()).contains(SQLException.class.getSimpleName());
        assertNoCustomerDataInAnyLog();
    }

    static Stream<Object> rejectedOrders() {
        return Stream.of(
                named("phone field longer than allowed", ORDER.replace(PHONE, PHONE + NAME.repeat(6))),
                named("address too long to store once encrypted", ORDER.replace(ADDRESS, ADDRESS.repeat(20))),
                named("address of one megabyte", ORDER.replace(ADDRESS, ADDRESS.repeat(40_000))),
                named("phone typed into the quantity as text", ORDER.replace("\"quantity\":1", "\"quantity\":\"" + PHONE + "\"")));
    }

    @ParameterizedTest
    @MethodSource("rejectedOrders")
    void orderRejectedAsABadRequestIsLoggedWithoutCustomerData(String body) throws Exception {
        create(body).andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.msg").value(not(containsString(ADDRESS))));

        verifyNoInteractions(orders);
        assertNoCustomerDataInAnyLog();
    }

    @Test
    void plainOrderClaimingToBeEncryptedIsLoggedWithoutCustomerData() throws Exception {
        harness.perform(claimingToBeEncrypted(json(CREATE_URL, ORDER))).andExpect(jsonPath("$.code").value(500));

        verifyNoInteractions(orders);
        assertThat(harness.errorLog().getRequestUrl()).isEqualTo(CREATE_URL);
        assertThat(harness.errorLog().getExceptionTime()).isNotNull();
        assertThat(harness.errorLog().getExceptionStackTrace()).startsWith(harness.errorLog().getExceptionName())
                .contains("ApiDecryptRequestWrapper");
        assertNoCustomerDataInTheErrorAndServiceLog();
    }

    static Stream<Object> ordersWithoutAValidLogin() {
        return Stream.of(
                named("plain", json(CREATE_URL, ORDER)),
                named("encrypted", claimingToBeEncrypted(json(CREATE_URL,
                        SecureUtil.aes(ENCRYPT_KEY.getBytes(StandardCharsets.UTF_8)).encryptBase64(ORDER)))));
    }

    @ParameterizedTest
    @MethodSource("ordersWithoutAValidLogin")
    void orderSentWithAnExpiredLoginIsLoggedWithoutCustomerData(MockHttpServletRequestBuilder order) throws Exception {
        harness.perform(order).andExpect(jsonPath("$.code").value(UNAUTHORIZED.getCode()));

        verifyNoInteractions(orders);
        assertThat(harness.accessLog().getRequestUrl()).isEqualTo(CREATE_URL);
        assertNoCustomerDataInAnyLog();
    }

    @Test
    void createdOrderIsReturnedAndLoggedWithoutCustomerData() throws Exception {
        RentalManualOrderCreateRespVO created = new RentalManualOrderCreateRespVO();
        created.setId(3L);
        created.setOrderNo("OFF-0000000000000000003");
        when(orders.createManualOrder(any())).thenReturn(created);

        create(ORDER).andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.orderNo").value("OFF-0000000000000000003"));

        verify(orders).createManualOrder(argThat(order ->
                PHONE.equals(order.getCustomer().getMobile()) && ADDRESS.equals(order.getDelivery().getReceiverAddress())));
        assertThat(harness.accessLog().getUserId()).isEqualTo(OPERATOR_ID);
        assertNoCustomerDataInAnyLog();
    }

    private ResultActions create(String body) throws Exception {
        return harness.perform(loggedIn(json(CREATE_URL, body).contentType("application/json;charset=UTF-8")));
    }

    private static String withoutClosingBrace(String json) {
        return json.substring(0, json.length() - 1);
    }

    private void assertServerErrorCanBeTraced(Class<? extends Exception> type, String stackFrame) {
        ApiErrorLogCreateReqDTO logged = harness.errorLog();
        assertThat(logged.getRequestUrl()).isEqualTo(CREATE_URL);
        assertThat(logged.getUserId()).isEqualTo(OPERATOR_ID);
        assertThat(logged.getExceptionTime()).isNotNull();
        assertThat(logged.getExceptionName()).isEqualTo(type.getName());
        assertThat(logged.getExceptionStackTrace()).startsWith(type.getName()).contains("\tat ", stackFrame);
        assertThat(harness.serviceLogText()).contains(type.getName(), stackFrame);
    }

    private void assertNoCustomerDataInAnyLog() {
        assertThat(JsonUtils.toJsonString(harness.accessLog())).as("infra_api_access_log").doesNotContain(CUSTOMER_TEXTS);
        assertNoCustomerDataInTheErrorAndServiceLog();
    }

    private void assertNoCustomerDataInTheErrorAndServiceLog() {
        assertThat(JsonUtils.toJsonString(harness.errorLogs())).as("infra_api_error_log").doesNotContain(CUSTOMER_TEXTS);
        assertThat(harness.serviceLogText()).as("service log").doesNotContain(CUSTOMER_TEXTS);
    }

}
