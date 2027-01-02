package cn.iocoder.yudao.framework.security.core.handler;

import cn.iocoder.yudao.framework.apilog.core.filter.ApiAccessLogFilter;
import cn.iocoder.yudao.framework.common.biz.infra.logger.ApiAccessLogCommonApi;
import cn.iocoder.yudao.framework.common.biz.infra.logger.ApiErrorLogCommonApi;
import cn.iocoder.yudao.framework.common.biz.infra.logger.dto.ApiAccessLogCreateReqDTO;
import cn.iocoder.yudao.framework.common.biz.system.oauth2.OAuth2TokenCommonApi;
import cn.iocoder.yudao.framework.common.biz.system.oauth2.dto.OAuth2AccessTokenCheckRespDTO;
import cn.iocoder.yudao.framework.common.biz.system.permission.PermissionCommonApi;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.security.config.AuthorizeRequestsCustomizer;
import cn.iocoder.yudao.framework.security.config.YudaoSecurityAutoConfiguration;
import cn.iocoder.yudao.framework.security.config.YudaoWebSecurityConfigurerAdapter;
import cn.iocoder.yudao.framework.web.config.WebProperties;
import cn.iocoder.yudao.framework.web.core.handler.GlobalExceptionHandler;
import cn.iocoder.yudao.framework.web.core.handler.GlobalResponseBodyHandler;
import cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils;
import jakarta.annotation.security.PermitAll;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RejectedRequestAccessLogTest {

    private final AnnotationConfigWebApplicationContext application = new AnnotationConfigWebApplicationContext();
    private final ApiAccessLogCommonApi accessLogs = mock(ApiAccessLogCommonApi.class);
    private MockMvc mockMvc;

    @BeforeEach
    void start() {
        application.setServletContext(new MockServletContext());
        application.getEnvironment().getPropertySources().addFirst(
                new MapPropertySource("test", Map.of("yudao.web.admin-ui.url", "http://admin.invalid")));
        application.register(Application.class);
        application.refresh();
        mockMvc = MockMvcBuilders.webAppContextSetup(application)
                .addFilters(new ApiAccessLogFilter(application.getBean(WebProperties.class), "test", accessLogs),
                        application.getBean("springSecurityFilterChain", Filter.class))
                .build();
    }

    @AfterEach
    void stop() {
        application.close();
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @CsvSource({
            "/admin-api/device/page, expired", "/admin-api/device/page, made-up", "/admin-api/device/page,",
            "/app-api/order/page, expired", "/app-api/order/page, made-up", "/app-api/order/page,"})
    void requestWithoutAValidLoginIsLoggedAs401(String url, String token) throws Exception {
        assertThat(responseTo(url, token)).isEqualTo("{\"code\":401,\"msg\":\"账号未登录\"}");

        assertLogged(url, 401, "账号未登录");
    }

    @ParameterizedTest
    @CsvSource({"/app-api/order/page", "/admin-api/closed/page"})
    void requestRefusedBeforeTheControllerIsLoggedAs403(String url) throws Exception {
        assertThat(responseTo(url, "admin")).isEqualTo("{\"code\":403,\"msg\":\"没有该操作权限\"}");

        assertLogged(url, 403, "没有该操作权限");
    }

    @ParameterizedTest
    @CsvSource({"expired", "made-up", "''"})
    void publicEndpointIsLoggedAsSuccessWhateverTheToken(String token) throws Exception {
        assertThat(responseTo("/admin-api/tenant/name", token)).startsWith("{\"code\":0,");

        assertLogged("/admin-api/tenant/name", 0, "");
    }

    @Test
    void businessErrorKeepsItsOwnCode() throws Exception {
        assertThat(responseTo("/admin-api/device/missing", "admin")).startsWith("{\"code\":1040001,");

        assertLogged("/admin-api/device/missing", 1040001, "设备不存在");
    }

    private String responseTo(String url, String token) throws Exception {
        MockHttpServletRequestBuilder request = get(url).servletPath(url);
        if (token != null && !token.isEmpty()) {
            request.header("Authorization", "Bearer " + token);
        }
        return mockMvc.perform(request).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private void assertLogged(String url, int resultCode, String resultMsg) {
        ArgumentCaptor<ApiAccessLogCreateReqDTO> logged = ArgumentCaptor.forClass(ApiAccessLogCreateReqDTO.class);
        verify(accessLogs).createApiAccessLogAsync(logged.capture());
        assertThat(logged.getValue().getRequestUrl()).isEqualTo(url);
        assertThat(logged.getValue().getResultCode()).isEqualTo(resultCode);
        assertThat(logged.getValue().getResultMsg()).isEqualTo(resultMsg);
    }

    @EnableWebMvc
    @EnableWebSecurity
    @Import({YudaoSecurityAutoConfiguration.class, YudaoWebSecurityConfigurerAdapter.class,
            GlobalResponseBodyHandler.class, Endpoints.class})
    static class Application {

        @Bean
        WebProperties webProperties() {
            return new WebProperties();
        }

        @Bean
        WebFrameworkUtils webFrameworkUtils(WebProperties webProperties) {
            return new WebFrameworkUtils(webProperties);
        }

        @Bean
        GlobalExceptionHandler globalExceptionHandler() {
            return new GlobalExceptionHandler("test", mock(ApiErrorLogCommonApi.class));
        }

        @Bean
        PermissionCommonApi permissionApi() {
            return mock(PermissionCommonApi.class);
        }

        @Bean
        OAuth2TokenCommonApi tokenApi() {
            OAuth2TokenCommonApi tokens = mock(OAuth2TokenCommonApi.class);
            when(tokens.checkAccessToken("expired")).thenThrow(new ServiceException(401, "访问令牌已过期"));
            when(tokens.checkAccessToken("made-up")).thenThrow(new ServiceException(401, "访问令牌不存在"));
            when(tokens.checkAccessToken("admin")).thenReturn(new OAuth2AccessTokenCheckRespDTO()
                    .setUserId(7L).setUserType(UserTypeEnum.ADMIN.getValue()).setTenantId(1L));
            return tokens;
        }

        @Bean
        AuthorizeRequestsCustomizer closedToEveryone() {
            return new AuthorizeRequestsCustomizer() {
                @Override
                public void customize(AuthorizeHttpRequestsConfigurer<HttpSecurity>
                                              .AuthorizationManagerRequestMatcherRegistry registry) {
                    registry.requestMatchers(buildAdminApi("/closed/**")).denyAll();
                }
            };
        }

    }

    @RestController
    static class Endpoints {

        @PermitAll
        @GetMapping("/admin-api/tenant/name")
        public CommonResult<String> tenantName() {
            return CommonResult.success("test");
        }

        @GetMapping("/admin-api/device/missing")
        public CommonResult<Boolean> missingDevice() {
            throw new ServiceException(1040001, "设备不存在");
        }

    }

}
