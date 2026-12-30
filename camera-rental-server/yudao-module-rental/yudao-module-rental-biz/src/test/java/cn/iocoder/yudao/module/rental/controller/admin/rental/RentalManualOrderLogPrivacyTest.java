package cn.iocoder.yudao.module.rental.controller.admin.rental;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import cn.hutool.crypto.SecureUtil;
import cn.iocoder.yudao.framework.apilog.core.filter.ApiAccessLogFilter;
import cn.iocoder.yudao.framework.common.biz.infra.logger.ApiAccessLogCommonApi;
import cn.iocoder.yudao.framework.common.biz.infra.logger.ApiErrorLogCommonApi;
import cn.iocoder.yudao.framework.common.biz.infra.logger.dto.ApiAccessLogCreateReqDTO;
import cn.iocoder.yudao.framework.common.biz.infra.logger.dto.ApiErrorLogCreateReqDTO;
import cn.iocoder.yudao.framework.common.enums.WebFilterOrderEnum;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.framework.common.util.servlet.ServletUtils;
import cn.iocoder.yudao.framework.encrypt.config.ApiEncryptProperties;
import cn.iocoder.yudao.framework.encrypt.core.filter.ApiEncryptFilter;
import cn.iocoder.yudao.framework.web.config.WebProperties;
import cn.iocoder.yudao.framework.web.core.filter.CacheRequestBodyFilter;
import cn.iocoder.yudao.framework.web.core.handler.GlobalExceptionHandler;
import cn.iocoder.yudao.framework.web.core.handler.GlobalResponseBodyHandler;
import cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalManualOrderCreateRespVO;
import cn.iocoder.yudao.module.rental.service.rental.RentalAddressParseService;
import cn.iocoder.yudao.module.rental.service.rental.RentalManualOrderService;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.test.web.servlet.setup.StandaloneMockMvcBuilder;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.UNAUTHORIZED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Named.named;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

class RentalManualOrderLogPrivacyTest {

    private static final String CREATE_URL = "/admin-api/rental/order/create-manual";
    private static final String OTHER_URL = "/admin-api/rental/order/confirm-outbound";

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

    private static final long OPERATOR_ID = 7L;
    private static final String ENCRYPT_KEY = "unit-test-key-16";
    private static final String LIST_PAGE = "list-page";

    private final RentalManualOrderService orders = mock(RentalManualOrderService.class);
    private final ApiErrorLogCommonApi errorLogs = mock(ApiErrorLogCommonApi.class);
    private final ApiAccessLogCommonApi accessLogs = mock(ApiAccessLogCommonApi.class);
    private final ListAppender<ILoggingEvent> serviceLog = new ListAppender<>();
    private MockMvc mockMvc;

    @BeforeEach
    void startServer() {
        new WebFrameworkUtils(new WebProperties());
        serviceLog.start();
        serviceLogger().addAppender(serviceLog);
        mockMvc = productionFilterChain();
    }

    @AfterEach
    void stopCapturingTheServiceLog() {
        serviceLogger().detachAppender(serviceLog);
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

        assertServerErrorCanBeTraced(CannotAcquireLockException.class, RentalManualOrderLogPrivacyTest.class.getName());
        assertThat(errorLog().getExceptionRootCauseMessage()).contains(SQLException.class.getSimpleName());
        assertNoCustomerDataInAnyLog();
    }

    static Stream<Object> rejectedOrders() {
        return Stream.of(
                named("phone field longer than allowed", ORDER.replace(PHONE, PHONE + NAME.repeat(6))),
                named("phone typed into the quantity as text", ORDER.replace("\"quantity\":1", "\"quantity\":\"" + PHONE + "\"")));
    }

    @ParameterizedTest
    @MethodSource("rejectedOrders")
    void orderRejectedAsABadRequestIsLoggedWithoutCustomerData(String body) throws Exception {
        create(body).andExpect(jsonPath("$.code").value(400));

        assertNoCustomerDataInAnyLog();
    }

    @Test
    void plainOrderClaimingToBeEncryptedIsLoggedWithoutCustomerData() throws Exception {
        mockMvc.perform(claimingToBeEncrypted(json(CREATE_URL, ORDER))).andExpect(jsonPath("$.code").value(500));

        verifyNoInteractions(orders);
        assertThat(errorLog().getRequestUrl()).isEqualTo(CREATE_URL);
        assertThat(errorLog().getExceptionTime()).isNotNull();
        assertThat(errorLog().getExceptionStackTrace()).startsWith(errorLog().getExceptionName())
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
        mockMvc.perform(order).andExpect(jsonPath("$.code").value(UNAUTHORIZED.getCode()));

        verifyNoInteractions(orders);
        assertThat(accessLog().getRequestUrl()).isEqualTo(CREATE_URL);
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
        assertThat(accessLog().getUserId()).isEqualTo(OPERATOR_ID);
        assertNoCustomerDataInAnyLog();
    }

    @Test
    void otherEndpointsKeepTheRequestAndTheExceptionMessageInTheirErrorLog() throws Exception {
        doThrow(new CannotAcquireLockException("order 42 is locked")).when(orders).confirmOutbound(42L);

        mockMvc.perform(loggedIn(fromListPage(json(OTHER_URL, "{\"orderId\":42}"))))
                .andExpect(jsonPath("$.code").value(500));

        assertThat(errorLog().getRequestParams()).contains("orderId", "42", LIST_PAGE);
        assertThat(errorLog().getExceptionMessage()).contains("order 42 is locked");
        assertThat(errorLog().getExceptionStackTrace()).contains("order 42 is locked");
        assertThat(serviceLogText()).contains("order 42 is locked");
        assertThat(accessLog().getRequestParams()).contains("orderId", "42", LIST_PAGE);
    }

    @Test
    void otherEndpointsKeepTheRequestInTheAccessLogWhenTheLoginExpired() throws Exception {
        mockMvc.perform(fromListPage(json(OTHER_URL, "{\"orderId\":42}")))
                .andExpect(jsonPath("$.code").value(UNAUTHORIZED.getCode()));

        assertThat(accessLog().getRequestParams()).contains("orderId", "42", LIST_PAGE);
    }

    @Test
    void otherEndpointsKeepTheRequestInTheErrorLogWhenDecryptionFails() throws Exception {
        mockMvc.perform(claimingToBeEncrypted(json(OTHER_URL, "{\"orderId\":42}")))
                .andExpect(jsonPath("$.code").value(500));

        assertThat(errorLog().getRequestParams()).contains("orderId", "42");
    }

    private ResultActions create(String body) throws Exception {
        return mockMvc.perform(loggedIn(json(CREATE_URL, body).contentType("application/json;charset=UTF-8")));
    }

    private static MockHttpServletRequestBuilder json(String url, String body) {
        return post(url).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static MockHttpServletRequestBuilder loggedIn(MockHttpServletRequestBuilder request) {
        return request.header("Authorization", "Bearer valid");
    }

    private static MockHttpServletRequestBuilder claimingToBeEncrypted(MockHttpServletRequestBuilder request) {
        return request.header("X-Api-Encrypt", "true");
    }

    private static MockHttpServletRequestBuilder fromListPage(MockHttpServletRequestBuilder request) {
        return request.queryParam("from", LIST_PAGE);
    }

    private static String withoutClosingBrace(String json) {
        return json.substring(0, json.length() - 1);
    }

    private void assertServerErrorCanBeTraced(Class<? extends Exception> type, String stackFrame) {
        ApiErrorLogCreateReqDTO logged = errorLog();
        assertThat(logged.getRequestUrl()).isEqualTo(CREATE_URL);
        assertThat(logged.getUserId()).isEqualTo(OPERATOR_ID);
        assertThat(logged.getExceptionTime()).isNotNull();
        assertThat(logged.getExceptionName()).isEqualTo(type.getName());
        assertThat(logged.getExceptionStackTrace()).startsWith(type.getName()).contains("\tat ", stackFrame);
        assertThat(serviceLogText()).contains(type.getName(), stackFrame);
    }

    private void assertNoCustomerDataInAnyLog() {
        assertThat(JsonUtils.toJsonString(accessLog())).as("infra_api_access_log").doesNotContain(CUSTOMER_TEXTS);
        assertNoCustomerDataInTheErrorAndServiceLog();
    }

    private void assertNoCustomerDataInTheErrorAndServiceLog() {
        ArgumentCaptor<ApiErrorLogCreateReqDTO> errors = ArgumentCaptor.forClass(ApiErrorLogCreateReqDTO.class);
        verify(errorLogs, atLeast(0)).createApiErrorLogAsync(errors.capture());
        assertThat(JsonUtils.toJsonString(errors.getAllValues())).as("infra_api_error_log").doesNotContain(CUSTOMER_TEXTS);
        assertThat(serviceLogText()).as("service log").doesNotContain(CUSTOMER_TEXTS);
    }

    private ApiErrorLogCreateReqDTO errorLog() {
        ArgumentCaptor<ApiErrorLogCreateReqDTO> logged = ArgumentCaptor.forClass(ApiErrorLogCreateReqDTO.class);
        verify(errorLogs).createApiErrorLogAsync(logged.capture());
        return logged.getValue();
    }

    private ApiAccessLogCreateReqDTO accessLog() {
        ArgumentCaptor<ApiAccessLogCreateReqDTO> logged = ArgumentCaptor.forClass(ApiAccessLogCreateReqDTO.class);
        verify(accessLogs).createApiAccessLogAsync(logged.capture());
        return logged.getValue();
    }

    private String serviceLogText() {
        return serviceLog.list.stream()
                .map(event -> event.getFormattedMessage() + "\n" + ThrowableProxyUtil.asString(event.getThrowableProxy()))
                .collect(Collectors.joining("\n"));
    }

    private static Logger serviceLogger() {
        return (Logger) LoggerFactory.getLogger("cn.iocoder.yudao");
    }

    private MockMvc productionFilterChain() {
        GlobalExceptionHandler exceptionHandler = new GlobalExceptionHandler("test", errorLogs);
        RequestMappingHandlerMapping mapping = new RequestMappingHandlerMapping();
        mapping.setPathPrefixes(Map.of("/admin-api", type -> true));
        ApiEncryptProperties encryption = new ApiEncryptProperties();
        encryption.setAlgorithm("AES");
        encryption.setRequestKey(ENCRYPT_KEY);
        encryption.setResponseKey(ENCRYPT_KEY);
        List<Registered> filters = new ArrayList<>(List.of(
                new Registered(WebFilterOrderEnum.REQUEST_BODY_CACHE_FILTER, new CacheRequestBodyFilter()),
                new Registered(WebFilterOrderEnum.API_ENCRYPT_FILTER,
                        new ApiEncryptFilter(new WebProperties(), encryption, mapping, exceptionHandler)),
                new Registered(WebFilterOrderEnum.API_ACCESS_LOG_FILTER,
                        new ApiAccessLogFilter(new WebProperties(), "test", accessLogs)),
                new Registered(SecurityProperties.DEFAULT_FILTER_ORDER,
                        (request, response, chain) -> {
                            HttpServletRequest http = (HttpServletRequest) request;
                            if (http.getHeader("Authorization") == null) {
                                ServletUtils.writeJSON((HttpServletResponse) response,
                                        CommonResult.error(UNAUTHORIZED));
                                return;
                            }
                            WebFrameworkUtils.setLoginUserId(request, OPERATOR_ID);
                            chain.doFilter(request, response);
                        })));
        try (AnnotationConfigApplicationContext rentalConfig = new AnnotationConfigApplicationContext(
                "cn.iocoder.yudao.module.rental.config")) {
            rentalConfig.getBeansOfType(FilterRegistrationBean.class).values().forEach(bean -> {
                FilterRegistrationBean<?> registration = bean;
                if (registration.isEnabled()) {
                    filters.add(new Registered(registration.getOrder(), registration.getFilter(),
                            registration.getUrlPatterns().toArray(String[]::new)));
                }
            });
        }
        filters.sort(Comparator.comparingInt(Registered::order));
        StandaloneMockMvcBuilder builder = MockMvcBuilders
                .standaloneSetup(new RentalOrderManualController(orders, mock(RentalAddressParseService.class)))
                .setControllerAdvice(exceptionHandler, new GlobalResponseBodyHandler())
                .setCustomHandlerMapping(() -> mapping);
        filters.forEach(filter -> builder.addFilter(filter.filter(), filter.urlPatterns()));
        return builder.build();
    }

    private record Registered(int order, Filter filter, String... urlPatterns) {
    }

}
