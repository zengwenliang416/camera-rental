package cn.iocoder.yudao.module.rental.controller.admin.rental;

import cn.iocoder.yudao.framework.common.biz.infra.logger.ApiErrorLogCommonApi;
import cn.iocoder.yudao.framework.common.biz.infra.logger.dto.ApiErrorLogCreateReqDTO;
import cn.iocoder.yudao.framework.web.config.WebProperties;
import cn.iocoder.yudao.framework.web.core.filter.CacheRequestBodyFilter;
import cn.iocoder.yudao.framework.web.core.handler.GlobalExceptionHandler;
import cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils;
import cn.iocoder.yudao.module.rental.config.RentalStaffRequestBodyHiddenFromLogsFilter;
import cn.iocoder.yudao.module.rental.service.admin.RentalCarryConcertService;
import cn.iocoder.yudao.module.rental.service.admin.RentalCarryTripService;
import cn.iocoder.yudao.module.rental.service.admin.RentalOfflineHandoverService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

class RentalStaffOfflineErrorLogTest {

    private static final String PHONE = "13800000000";

    private final RentalOfflineHandoverService handovers = mock(RentalOfflineHandoverService.class);
    private final ApiErrorLogCommonApi errorLogs = mock(ApiErrorLogCommonApi.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new RentalStaffOfflineController(handovers, mock(RentalCarryTripService.class),
                    mock(RentalCarryConcertService.class)))
            .setControllerAdvice(new GlobalExceptionHandler("test", errorLogs))
            .addFilters(new CacheRequestBodyFilter(), new RentalStaffRequestBodyHiddenFromLogsFilter())
            .build();

    @BeforeAll
    static void initWebFrameworkProperties() {
        new WebFrameworkUtils(new WebProperties());
    }

    @Test
    void lockWaitTimeoutDuringCheckoutIsLoggedWithoutTheCustomerPhone() throws Exception {
        when(handovers.checkout(any(), any())).thenThrow(new CannotAcquireLockException("Lock wait timeout exceeded"));

        ApiErrorLogCreateReqDTO logged = serverErrorLog(checkout(
                "{\"deviceId\":1,\"requestKey\":\"checkout-key-1\",\"customerMobile\":\"" + PHONE + "\"}"));

        assertThat(logged.getExceptionName()).isEqualTo(CannotAcquireLockException.class.getName());
        assertThat(everyText(logged)).doesNotContain(PHONE);
    }

    @Test
    void unreadableCheckoutBodyIsLoggedWithoutTheCustomerPhone() throws Exception {
        ApiErrorLogCreateReqDTO logged = serverErrorLog(checkout(
                "{\"deviceId\":{\"id\":1},\"requestKey\":\"checkout-key-1\",\"customerMobile\":\"" + PHONE + "\"}"));

        verifyNoInteractions(handovers);
        assertThat(everyText(logged)).doesNotContain(PHONE);
    }

    private static MockHttpServletRequestBuilder checkout(String body) {
        return post("/rental/staff/offline/checkout").contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private ApiErrorLogCreateReqDTO serverErrorLog(MockHttpServletRequestBuilder request) throws Exception {
        mockMvc.perform(request).andExpect(jsonPath("$.code").value(500));
        ArgumentCaptor<ApiErrorLogCreateReqDTO> logged = ArgumentCaptor.forClass(ApiErrorLogCreateReqDTO.class);
        verify(errorLogs).createApiErrorLogAsync(logged.capture());
        assertThat(logged.getValue().getRequestUrl()).isEqualTo("/rental/staff/offline/checkout");
        return logged.getValue();
    }

    private static String everyText(ApiErrorLogCreateReqDTO log) {
        return Stream.of(log.getRequestParams(), log.getExceptionMessage(), log.getExceptionRootCauseMessage(),
                        log.getExceptionStackTrace(), log.getRequestUrl())
                .map(String::valueOf)
                .collect(Collectors.joining("\n"));
    }

}
