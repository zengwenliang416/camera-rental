package cn.iocoder.yudao.framework.web.core.handler;

import cn.iocoder.yudao.framework.common.biz.infra.logger.ApiErrorLogCommonApi;
import cn.iocoder.yudao.framework.common.biz.infra.logger.dto.ApiErrorLogCreateReqDTO;
import cn.iocoder.yudao.framework.web.config.WebProperties;
import cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class GlobalExceptionHandlerErrorLogTest {

    private static final String URL = "/admin-api/rental/order/confirm-outbound";

    private final ApiErrorLogCommonApi errorLogs = mock(ApiErrorLogCommonApi.class);
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler("test", errorLogs);

    @BeforeEach
    void readUserTypesFromTheUrlPrefix() {
        new WebFrameworkUtils(new WebProperties());
    }

    @Test
    void exceptionWithoutAStackTraceFillsEveryColumn() {
        NullPointerException thrownByTheJvm = new NullPointerException();
        thrownByTheJvm.setStackTrace(new StackTraceElement[0]);

        ApiErrorLogCreateReqDTO logged = loggedFor(thrownByTheJvm);

        assertThat(logged).hasNoNullFieldsOrProperties();
        assertThat(logged.getRequestUrl()).isEqualTo(URL);
        assertThat(logged.getUserId()).isEqualTo(7L);
        assertThat(logged.getExceptionTime()).isCloseTo(LocalDateTime.now(), within(1, ChronoUnit.MINUTES));
        assertThat(logged.getExceptionName()).isEqualTo("java.lang.NullPointerException");
        assertThat(logged.getExceptionStackTrace()).contains("没有堆栈", "java.lang.NullPointerException");
        assertThat(logged.getExceptionClassName()).isEqualTo("没有堆栈");
        assertThat(logged.getExceptionFileName()).isEqualTo("没有堆栈");
        assertThat(logged.getExceptionMethodName()).isEqualTo("没有堆栈");
        assertThat(logged.getExceptionLineNumber()).isNegative();
    }

    @Test
    void exceptionWithAStackTraceKeepsItAndPointsAtTheThrowingLine() {
        IllegalStateException thrown = new IllegalStateException("order 42 is locked");
        StackTraceElement thrownAt = thrown.getStackTrace()[0];

        ApiErrorLogCreateReqDTO logged = loggedFor(thrown);

        assertThat(logged.getExceptionStackTrace())
                .startsWith("java.lang.IllegalStateException: order 42 is locked")
                .contains("\tat " + thrownAt)
                .doesNotContain("没有堆栈");
        assertThat(logged.getExceptionClassName()).isEqualTo(getClass().getName());
        assertThat(logged.getExceptionFileName()).isEqualTo("GlobalExceptionHandlerErrorLogTest.java");
        assertThat(logged.getExceptionMethodName())
                .isEqualTo("exceptionWithAStackTraceKeepsItAndPointsAtTheThrowingLine");
        assertThat(logged.getExceptionLineNumber()).isEqualTo(thrownAt.getLineNumber());
    }

    @Test
    void exceptionCausedByOneWithoutAStackTracePointsAtItsOwnThrowingLine() {
        NullPointerException thrownByTheJvm = new NullPointerException();
        thrownByTheJvm.setStackTrace(new StackTraceElement[0]);
        IllegalStateException thrown = new IllegalStateException("order 42 is locked", thrownByTheJvm);
        StackTraceElement thrownAt = thrown.getStackTrace()[0];

        ApiErrorLogCreateReqDTO logged = loggedFor(thrown);

        assertThat(logged.getExceptionStackTrace())
                .startsWith("java.lang.IllegalStateException: order 42 is locked")
                .contains("\tat " + thrownAt)
                .doesNotContain("没有堆栈");
        assertThat(logged.getExceptionClassName()).isEqualTo(getClass().getName());
        assertThat(logged.getExceptionFileName()).isEqualTo("GlobalExceptionHandlerErrorLogTest.java");
        assertThat(logged.getExceptionMethodName())
                .isEqualTo("exceptionCausedByOneWithoutAStackTracePointsAtItsOwnThrowingLine");
        assertThat(logged.getExceptionLineNumber()).isEqualTo(thrownAt.getLineNumber());
    }

    private ApiErrorLogCreateReqDTO loggedFor(Exception exception) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", URL);
        request.setServletPath(URL);
        WebFrameworkUtils.setLoginUserId(request, 7L);

        assertThat(handler.allExceptionHandler(request, exception).getCode()).isEqualTo(500);

        ArgumentCaptor<ApiErrorLogCreateReqDTO> logged = ArgumentCaptor.forClass(ApiErrorLogCreateReqDTO.class);
        verify(errorLogs).createApiErrorLogAsync(logged.capture());
        return logged.getValue();
    }

}
