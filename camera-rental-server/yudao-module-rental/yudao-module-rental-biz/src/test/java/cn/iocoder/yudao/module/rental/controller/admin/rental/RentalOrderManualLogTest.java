package cn.iocoder.yudao.module.rental.controller.admin.rental;

import cn.iocoder.yudao.framework.apilog.core.filter.ApiAccessLogFilter;
import cn.iocoder.yudao.framework.common.biz.infra.logger.ApiAccessLogCommonApi;
import cn.iocoder.yudao.framework.common.biz.infra.logger.ApiErrorLogCommonApi;
import cn.iocoder.yudao.framework.common.biz.infra.logger.dto.ApiAccessLogCreateReqDTO;
import cn.iocoder.yudao.framework.common.biz.infra.logger.dto.ApiErrorLogCreateReqDTO;
import cn.iocoder.yudao.framework.common.biz.system.oauth2.OAuth2TokenCommonApi;
import cn.iocoder.yudao.framework.common.biz.system.oauth2.dto.OAuth2AccessTokenCheckRespDTO;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.enums.WebFilterOrderEnum;
import cn.iocoder.yudao.framework.security.core.filter.TokenAuthenticationFilter;
import cn.iocoder.yudao.framework.security.core.handler.AuthenticationEntryPointImpl;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.web.config.WebProperties;
import cn.iocoder.yudao.framework.web.core.filter.CacheRequestBodyFilter;
import cn.iocoder.yudao.framework.web.core.handler.GlobalExceptionHandler;
import cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils;
import cn.iocoder.yudao.module.rental.config.RentalRequestBodyHiddenFromLogsConfiguration;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalManualOrderCreateReqVO;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalManualOrderCreateRespVO;
import cn.iocoder.yudao.module.rental.service.rental.RentalAddressParseService;
import cn.iocoder.yudao.module.rental.service.rental.RentalManualOrderService;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.test.web.servlet.setup.StandaloneMockMvcBuilder;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.method.HandlerTypePredicate;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.INTERNAL_SERVER_ERROR;
import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.UNAUTHORIZED;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

class RentalOrderManualLogTest {

    private static final String PHONE = "19900001111";
    private static final String NAME = "测试客户甲";
    private static final String ADDRESS = "虚构市测试路 1 号";
    private static final String CREATE_URL = "/admin-api/rental/order/create-manual";
    private static final String CONFIRM_OUTBOUND_URL = "/admin-api/rental/order/confirm-outbound";
    private static final Long OPERATOR_ID = 42L;
    private static final String SIGNED_IN = "signed-in-access-token";
    private static final String EXPIRED = "expired-access-token";
    private static final String ORDER = """
            {"customer":{"name":"%1$s","mobile":"%2$s","wechatId":"%2$s"},
             "items":[{"modelCode":"T29-CAM","quantity":1,"deviceIds":[9101],"rentAmount":12345}],
             "billableStartDate":"2027-01-02","billableEndDate":"2027-01-04","depositAmount":50000,
             "delivery":{"method":"SELF_DELIVERY","receiverName":"%1$s","receiverMobile":"%2$s",
                         "receiverAddress":"%3$s","remark":"到楼下打 %2$s"}}
            """.formatted(NAME, PHONE, ADDRESS);

    private final RentalManualOrderService manualOrders = mock(RentalManualOrderService.class);
    private final ApiErrorLogCommonApi errorLogs = mock(ApiErrorLogCommonApi.class);
    private final ApiAccessLogCommonApi accessLogs = mock(ApiAccessLogCommonApi.class);
    private final OAuth2TokenCommonApi tokens = mock(OAuth2TokenCommonApi.class);
    private final MockMvc mockMvc = productionFilterChain();

    @BeforeAll
    static void initWebFrameworkProperties() {
        new WebFrameworkUtils(new WebProperties());
    }

    RentalOrderManualLogTest() {
        when(tokens.checkAccessToken(SIGNED_IN)).thenReturn(new OAuth2AccessTokenCheckRespDTO()
                .setUserId(OPERATOR_ID).setUserType(UserTypeEnum.ADMIN.getValue()).setTenantId(1L));
        when(tokens.checkAccessToken(EXPIRED)).thenThrow(exception(UNAUTHORIZED));
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    static Stream<Arguments> unreadableOrders() {
        return Stream.of(
                Arguments.of("missing closing brace", ORDER.substring(0, ORDER.lastIndexOf('}'))),
                Arguments.of("object where a number belongs",
                        ORDER.replace("\"depositAmount\":50000", "\"depositAmount\":{\"note\":\"" + PHONE + "\"}")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unreadableOrders")
    void unreadableOrderIsLoggedAsAServerErrorWithoutTheCustomer(String defect, String body) throws Exception {
        ApiErrorLogCreateReqDTO errorLog = serverError(signedIn(CREATE_URL, body));

        verifyNoInteractions(manualOrders);
        assertTraceable(errorLog, HttpMessageNotReadableException.class);
        assertThat(everyText(errorLog)).doesNotContain(PHONE, NAME, ADDRESS);
        assertThat(String.valueOf(accessLog().getRequestParams())).doesNotContain(PHONE, NAME, ADDRESS);
    }

    @Test
    void lockWaitTimeoutIsLoggedAsAServerErrorWithoutTheCustomer() throws Exception {
        when(manualOrders.createManualOrder(any()))
                .thenThrow(new CannotAcquireLockException("Lock wait timeout exceeded; try restarting transaction"));

        ApiErrorLogCreateReqDTO errorLog = serverError(signedIn(CREATE_URL, ORDER));

        assertTraceable(errorLog, CannotAcquireLockException.class);
        assertThat(everyText(errorLog)).doesNotContain(PHONE, NAME, ADDRESS);
        assertThat(String.valueOf(accessLog().getRequestParams())).doesNotContain(PHONE, NAME, ADDRESS);
    }

    @Test
    void orderSentWithAnExpiredTokenIsAccessLoggedWithoutTheCustomer() throws Exception {
        mockMvc.perform(json(CREATE_URL, ORDER).header("Authorization", "Bearer " + EXPIRED))
                .andExpect(jsonPath("$.code").value(UNAUTHORIZED.getCode()));

        verifyNoInteractions(manualOrders, errorLogs);
        ApiAccessLogCreateReqDTO accessLog = accessLog();
        assertThat(accessLog.getRequestUrl()).isEqualTo(CREATE_URL);
        assertThat(String.valueOf(accessLog.getRequestParams())).doesNotContain(PHONE, NAME, ADDRESS);
    }

    @Test
    void validOrderReachesTheServiceWholeAndIsAccessLoggedWithoutTheCustomer() throws Exception {
        RentalManualOrderCreateRespVO created = new RentalManualOrderCreateRespVO();
        created.setId(7L);
        created.setOrderNo("OFF-0000000000000000007");
        when(manualOrders.createManualOrder(any())).thenReturn(created);

        mockMvc.perform(signedIn(CREATE_URL, ORDER))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.orderNo").value("OFF-0000000000000000007"));

        ArgumentCaptor<RentalManualOrderCreateReqVO> received =
                ArgumentCaptor.forClass(RentalManualOrderCreateReqVO.class);
        verify(manualOrders).createManualOrder(received.capture());
        assertThat(received.getValue().getCustomer().getMobile()).isEqualTo(PHONE);
        assertThat(received.getValue().getCustomer().getName()).isEqualTo(NAME);
        assertThat(received.getValue().getDelivery().getReceiverAddress()).isEqualTo(ADDRESS);
        assertThat(received.getValue().getItems().get(0).getDeviceIds()).containsExactly(9101L);
        assertThat(String.valueOf(accessLog().getRequestParams())).doesNotContain(PHONE, NAME, ADDRESS);
    }

    @Test
    void otherEndpointsStillLogTheirRequestBody() throws Exception {
        String unreadable = "{\"orderId\":{\"id\":1},\"note\":\"kept-for-troubleshooting\"}";

        mockMvc.perform(json(CONFIRM_OUTBOUND_URL, "{\"orderId\":1,\"note\":\"kept-after-expiry\"}")
                        .header("Authorization", "Bearer " + EXPIRED))
                .andExpect(jsonPath("$.code").value(UNAUTHORIZED.getCode()));
        ApiErrorLogCreateReqDTO errorLog = serverError(signedIn(CONFIRM_OUTBOUND_URL, unreadable));

        assertThat(errorLog.getRequestParams()).contains("kept-for-troubleshooting");
        ArgumentCaptor<ApiAccessLogCreateReqDTO> accessLogged = ArgumentCaptor.forClass(ApiAccessLogCreateReqDTO.class);
        verify(accessLogs, times(2)).createApiAccessLogAsync(accessLogged.capture());
        assertThat(accessLogged.getAllValues()).extracting(ApiAccessLogCreateReqDTO::getRequestParams)
                .anySatisfy(params -> assertThat(params).contains("kept-for-troubleshooting"))
                .anySatisfy(params -> assertThat(params).contains("kept-after-expiry"));
    }

    private static MockHttpServletRequestBuilder json(String url, String body) {
        return post(url).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static MockHttpServletRequestBuilder signedIn(String url, String body) {
        return json(url, body).header("Authorization", "Bearer " + SIGNED_IN);
    }

    private ApiErrorLogCreateReqDTO serverError(MockHttpServletRequestBuilder request) throws Exception {
        mockMvc.perform(request).andExpect(jsonPath("$.code").value(INTERNAL_SERVER_ERROR.getCode()));
        ArgumentCaptor<ApiErrorLogCreateReqDTO> logged = ArgumentCaptor.forClass(ApiErrorLogCreateReqDTO.class);
        verify(errorLogs).createApiErrorLogAsync(logged.capture());
        return logged.getValue();
    }

    private ApiAccessLogCreateReqDTO accessLog() {
        ArgumentCaptor<ApiAccessLogCreateReqDTO> logged = ArgumentCaptor.forClass(ApiAccessLogCreateReqDTO.class);
        verify(accessLogs).createApiAccessLogAsync(logged.capture());
        return logged.getValue();
    }

    private static void assertTraceable(ApiErrorLogCreateReqDTO errorLog, Class<? extends Throwable> thrown) {
        assertThat(errorLog.getRequestUrl()).isEqualTo(CREATE_URL);
        assertThat(errorLog.getRequestMethod()).isEqualTo("POST");
        assertThat(errorLog.getUserId()).isEqualTo(OPERATOR_ID);
        assertThat(errorLog.getExceptionTime()).isNotNull();
        assertThat(errorLog.getExceptionName()).isEqualTo(thrown.getName());
        assertThat(errorLog.getExceptionStackTrace()).contains(thrown.getName()).contains("\tat ");
    }

    private static String everyText(ApiErrorLogCreateReqDTO log) {
        return Stream.of(log.getRequestParams(), log.getExceptionMessage(), log.getExceptionRootCauseMessage(),
                        log.getExceptionStackTrace(), log.getRequestUrl())
                .map(String::valueOf)
                .collect(Collectors.joining("\n"));
    }

    private MockMvc productionFilterChain() {
        FilterRegistrationBean<?> bodyHidden = new RentalRequestBodyHiddenFromLogsConfiguration()
                .rentalRequestBodyHiddenFromLogsFilter();
        GlobalExceptionHandler exceptionHandler = new GlobalExceptionHandler("test", errorLogs);
        List<Registered> filters = new ArrayList<>(List.of(
                new Registered(WebFilterOrderEnum.REQUEST_BODY_CACHE_FILTER, new CacheRequestBodyFilter()),
                new Registered(bodyHidden.getOrder(), bodyHidden.getFilter(),
                        bodyHidden.getUrlPatterns().toArray(String[]::new)),
                new Registered(WebFilterOrderEnum.API_ACCESS_LOG_FILTER,
                        new ApiAccessLogFilter(new WebProperties(), "test", accessLogs)),
                new Registered(org.springframework.boot.autoconfigure.security.SecurityProperties.DEFAULT_FILTER_ORDER,
                        new TokenAuthenticationFilter(
                                new cn.iocoder.yudao.framework.security.config.SecurityProperties(),
                                exceptionHandler, tokens)),
                new Registered(org.springframework.boot.autoconfigure.security.SecurityProperties.DEFAULT_FILTER_ORDER,
                        new RejectAnonymousRequests())));
        filters.sort(Comparator.comparingInt(Registered::order));
        StandaloneMockMvcBuilder builder = MockMvcBuilders
                .standaloneSetup(new RentalOrderManualController(manualOrders, mock(RentalAddressParseService.class)))
                .setCustomHandlerMapping(RentalOrderManualLogTest::adminApiHandlerMapping)
                .setControllerAdvice(exceptionHandler);
        filters.forEach(registered -> builder.addFilter(registered.filter(), registered.urlPatterns()));
        return builder.build();
    }

    private static RequestMappingHandlerMapping adminApiHandlerMapping() {
        RequestMappingHandlerMapping mapping = new RequestMappingHandlerMapping();
        mapping.setPathPrefixes(Map.of(new WebProperties().getAdminApi().getPrefix(),
                HandlerTypePredicate.forAnnotation(RestController.class)));
        return mapping;
    }

    private record Registered(int order, Filter filter, String... urlPatterns) {
    }

    private static final class RejectAnonymousRequests extends OncePerRequestFilter {

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            if (SecurityFrameworkUtils.getLoginUser() == null) {
                new AuthenticationEntryPointImpl().commence(request, response,
                        new InsufficientAuthenticationException("no login user"));
                return;
            }
            chain.doFilter(request, response);
        }

    }

}
