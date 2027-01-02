package cn.iocoder.yudao.module.rental.controller.admin.rental;

import cn.iocoder.yudao.framework.apilog.core.filter.ApiAccessLogFilter;
import cn.iocoder.yudao.framework.common.biz.infra.logger.ApiAccessLogCommonApi;
import cn.iocoder.yudao.framework.common.biz.infra.logger.ApiErrorLogCommonApi;
import cn.iocoder.yudao.framework.common.biz.infra.logger.dto.ApiAccessLogCreateReqDTO;
import cn.iocoder.yudao.framework.common.biz.system.oauth2.OAuth2TokenCommonApi;
import cn.iocoder.yudao.framework.common.enums.WebFilterOrderEnum;
import cn.iocoder.yudao.framework.security.core.filter.TokenAuthenticationFilter;
import cn.iocoder.yudao.framework.security.core.handler.AuthenticationEntryPointImpl;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.web.config.WebProperties;
import cn.iocoder.yudao.framework.web.core.filter.CacheRequestBodyFilter;
import cn.iocoder.yudao.framework.web.core.handler.GlobalExceptionHandler;
import cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils;
import cn.iocoder.yudao.module.rental.config.RentalStaffOfflineWebConfiguration;
import cn.iocoder.yudao.module.rental.service.admin.RentalCarryConcertService;
import cn.iocoder.yudao.module.rental.service.admin.RentalCarryTripService;
import cn.iocoder.yudao.module.rental.service.admin.RentalOfflineHandoverService;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.test.web.servlet.setup.StandaloneMockMvcBuilder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.UNAUTHORIZED;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

class RentalStaffOfflineAccessLogTest {

    private static final String PHONE = "13800000000";
    private static final String CHECKOUT_URL = "/admin-api/rental/staff/offline/checkout";
    private static final String CHECKOUT_BODY =
            "{\"deviceId\":1,\"requestKey\":\"checkout-key-1\",\"customerMobile\":\"" + PHONE + "\"}";

    private final RentalOfflineHandoverService handovers = mock(RentalOfflineHandoverService.class);
    private final ApiAccessLogCommonApi accessLogs = mock(ApiAccessLogCommonApi.class);
    private final OAuth2TokenCommonApi tokens = mock(OAuth2TokenCommonApi.class);

    @BeforeAll
    static void initWebFrameworkProperties() {
        new WebFrameworkUtils(new WebProperties());
    }

    @BeforeEach
    void startAnonymous() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void checkoutWithAnExpiredTokenIsLoggedWithoutTheCustomerPhone() throws Exception {
        when(tokens.checkAccessToken(anyString())).thenThrow(exception(UNAUTHORIZED));

        ApiAccessLogCreateReqDTO logged = rejectedAndLogged(post(CHECKOUT_URL)
                .header("Authorization", "Bearer expired-access-token")
                .contentType(MediaType.APPLICATION_JSON).content(CHECKOUT_BODY));

        assertThat(String.valueOf(logged.getRequestParams())).doesNotContain(PHONE);
    }

    @Test
    void checkoutWithoutLoggingInIsLoggedWithoutTheCustomerPhone() throws Exception {
        ApiAccessLogCreateReqDTO logged = rejectedAndLogged(post(CHECKOUT_URL)
                .contentType(MediaType.APPLICATION_JSON).content(CHECKOUT_BODY));

        assertThat(String.valueOf(logged.getRequestParams())).doesNotContain(PHONE);
    }

    private ApiAccessLogCreateReqDTO rejectedAndLogged(MockHttpServletRequestBuilder request) throws Exception {
        productionFilterChain().perform(request).andExpect(jsonPath("$.code").value(UNAUTHORIZED.getCode()));
        verifyNoInteractions(handovers);
        ArgumentCaptor<ApiAccessLogCreateReqDTO> logged = ArgumentCaptor.forClass(ApiAccessLogCreateReqDTO.class);
        verify(accessLogs).createApiAccessLogAsync(logged.capture());
        assertThat(logged.getValue().getRequestUrl()).isEqualTo(CHECKOUT_URL);
        assertThat(logged.getValue().getResultCode()).isEqualTo(UNAUTHORIZED.getCode());
        return logged.getValue();
    }

    private MockMvc productionFilterChain() {
        FilterRegistrationBean<?> bodyHidden = new RentalStaffOfflineWebConfiguration()
                .rentalStaffRequestBodyHiddenFromLogsFilter();
        GlobalExceptionHandler exceptionHandler = new GlobalExceptionHandler("test", mock(ApiErrorLogCommonApi.class));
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
                .standaloneSetup(new RentalStaffOfflineController(handovers, mock(RentalCarryTripService.class),
                    mock(RentalCarryConcertService.class)));
        filters.forEach(registered -> builder.addFilter(registered.filter(), registered.urlPatterns()));
        return builder.build();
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
