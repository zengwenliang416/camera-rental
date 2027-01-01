package cn.iocoder.yudao.module.rental.controller;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import cn.iocoder.yudao.framework.apilog.core.filter.ApiAccessLogFilter;
import cn.iocoder.yudao.framework.apilog.core.interceptor.ApiAccessLogInterceptor;
import cn.iocoder.yudao.framework.common.biz.infra.logger.ApiAccessLogCommonApi;
import cn.iocoder.yudao.framework.common.biz.infra.logger.ApiErrorLogCommonApi;
import cn.iocoder.yudao.framework.common.biz.infra.logger.dto.ApiAccessLogCreateReqDTO;
import cn.iocoder.yudao.framework.common.biz.infra.logger.dto.ApiErrorLogCreateReqDTO;
import cn.iocoder.yudao.framework.common.enums.WebFilterOrderEnum;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.framework.encrypt.config.ApiEncryptProperties;
import cn.iocoder.yudao.framework.encrypt.core.filter.ApiEncryptFilter;
import cn.iocoder.yudao.framework.security.core.handler.AuthenticationEntryPointImpl;
import cn.iocoder.yudao.framework.web.config.WebProperties;
import cn.iocoder.yudao.framework.web.core.filter.CacheRequestBodyFilter;
import cn.iocoder.yudao.framework.web.core.handler.GlobalExceptionHandler;
import cn.iocoder.yudao.framework.web.core.handler.GlobalResponseBodyHandler;
import cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.test.web.servlet.setup.StandaloneMockMvcBuilder;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

public final class RentalLogPrivacyHarness {

    public static final long OPERATOR_ID = 7L;
    public static final String ENCRYPT_KEY = "unit-test-key-16";
    public static final String FAILURE_AFTER_ACCESS_LOG_HEADER = "X-Test-Fail-After-Access-Log";

    private static final WebProperties WEB = new WebProperties();

    private final ApiErrorLogCommonApi errorLogs = mock(ApiErrorLogCommonApi.class);
    private final ApiAccessLogCommonApi accessLogs = mock(ApiAccessLogCommonApi.class);
    private final ListAppender<ILoggingEvent> serviceLog = new ListAppender<>();
    private final MockMvc mockMvc;

    public RentalLogPrivacyHarness(Object... controllers) {
        new WebFrameworkUtils(WEB);
        serviceLog.start();
        serviceLogger().addAppender(serviceLog);
        mockMvc = productionFilterChain(controllers);
    }

    public void stop() {
        serviceLogger().detachAppender(serviceLog);
    }

    public static Map<String, Predicate<Class<?>>> apiPathPrefixes() {
        AntPathMatcher packages = new AntPathMatcher(".");
        Map<String, Predicate<Class<?>>> prefixes = new LinkedHashMap<>();
        for (WebProperties.Api api : List.of(WEB.getAdminApi(), WEB.getAppApi())) {
            prefixes.put(api.getPrefix(), type -> packages.match(api.getController(), type.getPackageName()));
        }
        return prefixes;
    }

    public static MockHttpServletRequestBuilder json(String url, String body) {
        return post(url).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    public static MockHttpServletRequestBuilder loggedIn(MockHttpServletRequestBuilder request) {
        return request.header("Authorization", "Bearer valid");
    }

    public static MockHttpServletRequestBuilder claimingToBeEncrypted(MockHttpServletRequestBuilder request) {
        return request.header("X-Api-Encrypt", "true");
    }

    public static MockHttpServletRequestBuilder failingAfterTheAccessLog(MockHttpServletRequestBuilder request,
                                                                         String failure) {
        return request.header(FAILURE_AFTER_ACCESS_LOG_HEADER, failure);
    }

    public ResultActions perform(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request);
    }

    public ApiErrorLogCreateReqDTO errorLog() {
        ArgumentCaptor<ApiErrorLogCreateReqDTO> logged = ArgumentCaptor.forClass(ApiErrorLogCreateReqDTO.class);
        verify(errorLogs).createApiErrorLogAsync(logged.capture());
        return logged.getValue();
    }

    public List<ApiErrorLogCreateReqDTO> errorLogs() {
        ArgumentCaptor<ApiErrorLogCreateReqDTO> logged = ArgumentCaptor.forClass(ApiErrorLogCreateReqDTO.class);
        verify(errorLogs, atLeast(0)).createApiErrorLogAsync(logged.capture());
        return logged.getAllValues();
    }

    public ApiAccessLogCreateReqDTO accessLog() {
        ArgumentCaptor<ApiAccessLogCreateReqDTO> logged = ArgumentCaptor.forClass(ApiAccessLogCreateReqDTO.class);
        verify(accessLogs).createApiAccessLogAsync(logged.capture());
        return logged.getValue();
    }

    public List<ApiAccessLogCreateReqDTO> accessLogs() {
        ArgumentCaptor<ApiAccessLogCreateReqDTO> logged = ArgumentCaptor.forClass(ApiAccessLogCreateReqDTO.class);
        verify(accessLogs, atLeast(0)).createApiAccessLogAsync(logged.capture());
        return logged.getAllValues();
    }

    public String serviceLogText() {
        return serviceLog.list.stream()
                .map(event -> event.getFormattedMessage() + "\n" + ThrowableProxyUtil.asString(event.getThrowableProxy()))
                .collect(Collectors.joining("\n"));
    }

    public void assertNoneOfTheseInAnyLog(String... texts) {
        assertThat(JsonUtils.toJsonString(accessLogs())).as("infra_api_access_log").doesNotContain(texts);
        assertThat(JsonUtils.toJsonString(errorLogs())).as("infra_api_error_log").doesNotContain(texts);
        assertThat(serviceLogText()).as("service log").doesNotContain(texts);
    }

    private static Logger serviceLogger() {
        return (Logger) LoggerFactory.getLogger("cn.iocoder.yudao");
    }

    private MockMvc productionFilterChain(Object... controllers) {
        GlobalExceptionHandler exceptionHandler = new GlobalExceptionHandler("test", errorLogs);
        RequestMappingHandlerMapping mapping = new RequestMappingHandlerMapping();
        mapping.setPathPrefixes(apiPathPrefixes());
        ApiEncryptProperties encryption = new ApiEncryptProperties();
        encryption.setAlgorithm("AES");
        encryption.setRequestKey(ENCRYPT_KEY);
        encryption.setResponseKey(ENCRYPT_KEY);
        List<Registered> filters = new ArrayList<>(List.of(
                new Registered(WebFilterOrderEnum.REQUEST_BODY_CACHE_FILTER, new CacheRequestBodyFilter()),
                new Registered(WebFilterOrderEnum.API_ENCRYPT_FILTER,
                        new ApiEncryptFilter(WEB, encryption, mapping, exceptionHandler)),
                new Registered(WebFilterOrderEnum.API_ACCESS_LOG_FILTER,
                        new ApiAccessLogFilter(WEB, "test", accessLogs)),
                new Registered(WebFilterOrderEnum.XSS_FILTER, (request, response, chain) -> {
                    String failure = ((HttpServletRequest) request).getHeader(FAILURE_AFTER_ACCESS_LOG_HEADER);
                    if (failure != null) {
                        throw new IllegalStateException(failure);
                    }
                    chain.doFilter(request, response);
                }),
                new Registered(SecurityProperties.DEFAULT_FILTER_ORDER, (request, response, chain) -> {
                    HttpServletRequest http = (HttpServletRequest) request;
                    if (http.getHeader("Authorization") != null) {
                        WebFrameworkUtils.setLoginUserId(request, OPERATOR_ID);
                    } else if (http.getRequestURI().startsWith(WEB.getAdminApi().getPrefix())) {
                        new AuthenticationEntryPointImpl().commence(http, (HttpServletResponse) response,
                                new InsufficientAuthenticationException("no login user"));
                        return;
                    }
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
        StandaloneMockMvcBuilder builder = MockMvcBuilders.standaloneSetup(controllers)
                .setControllerAdvice(exceptionHandler, new GlobalResponseBodyHandler())
                .setCustomHandlerMapping(() -> mapping)
                .addInterceptors(new ApiAccessLogInterceptor());
        filters.forEach(filter -> builder.addFilter(filter.filter(), filter.urlPatterns()));
        return builder.build();
    }

    private record Registered(int order, Filter filter, String... urlPatterns) {
    }

}
