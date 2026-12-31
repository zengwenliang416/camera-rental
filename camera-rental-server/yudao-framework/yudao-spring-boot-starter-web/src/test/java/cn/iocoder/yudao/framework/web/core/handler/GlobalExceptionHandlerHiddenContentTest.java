package cn.iocoder.yudao.framework.web.core.handler;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import cn.iocoder.yudao.framework.common.biz.infra.logger.ApiErrorLogCommonApi;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.springframework.core.MethodParameter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.function.BiFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Named.named;
import static org.mockito.Mockito.mock;

class GlobalExceptionHandlerHiddenContentTest {

    private static final String TYPED_IN = "假名测试丁号19900007777";

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler("test", mock(ApiErrorLogCommonApi.class));
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin-api/rental/order/staff-page");
    private final ListAppender<ILoggingEvent> serviceLog = new ListAppender<>();

    @BeforeEach
    void bindTheRequest() {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        serviceLog.start();
        handlerLogger().addAppender(serviceLog);
    }

    @AfterEach
    void unbindTheRequest() {
        handlerLogger().detachAppender(serviceLog);
        RequestContextHolder.resetRequestAttributes();
    }

    static Stream<Object> valuesOfTheWrongType() {
        return Stream.of(
                named("query parameter of the wrong type", rejection(
                        (handler, value) -> handler.methodArgumentTypeMismatchExceptionHandler(typeMismatch(value)))),
                named("query object field of the wrong type", rejection(
                        (handler, value) -> handler.bindExceptionHandler(new BindException(bindingFailure(value))))),
                named("validated object field of the wrong type", rejection(
                        (handler, value) -> handler.methodArgumentNotValidExceptionExceptionHandler(
                                new MethodArgumentNotValidException(parameter(), bindingFailure(value))))));
    }

    @ParameterizedTest
    @MethodSource("valuesOfTheWrongType")
    void valueOfTheWrongTypeIsNotEchoedForRequestsHiddenFromLogs(
            BiFunction<GlobalExceptionHandler, String, CommonResult<?>> rejection) {
        WebFrameworkUtils.hideContentFromLogs(request);

        CommonResult<?> result = rejection.apply(handler, TYPED_IN);

        assertThat(result.getCode()).isEqualTo(400);
        assertThat(result.getMsg()).isEqualTo("请求参数类型错误");
        assertThat(serviceLogText()).isNotBlank().doesNotContain(TYPED_IN);
    }

    @ParameterizedTest
    @MethodSource("valuesOfTheWrongType")
    void valueOfTheWrongTypeIsStillEchoedForOtherRequests(
            BiFunction<GlobalExceptionHandler, String, CommonResult<?>> rejection) {
        CommonResult<?> result = rejection.apply(handler, TYPED_IN);

        assertThat(result.getCode()).isEqualTo(400);
        assertThat(result.getMsg()).contains(TYPED_IN);
        assertThat(serviceLogText()).contains(TYPED_IN);
    }

    @Test
    void validationMessageStaysForRequestsHiddenFromLogs() {
        WebFrameworkUtils.hideContentFromLogs(request);
        BeanPropertyBindingResult result = new BeanPropertyBindingResult(new Object(), "req");
        result.addError(new FieldError("req", "senderMobile", TYPED_IN, false, new String[]{"Pattern"}, null,
                "发件人手机号格式不正确"));

        CommonResult<?> rejected = handler.methodArgumentNotValidExceptionExceptionHandler(
                new MethodArgumentNotValidException(parameter(), result));

        assertThat(rejected.getMsg()).isEqualTo("请求参数不正确:发件人手机号格式不正确");
        assertThat(serviceLogText()).doesNotContain(TYPED_IN);
    }

    private static BiFunction<GlobalExceptionHandler, String, CommonResult<?>> rejection(
            BiFunction<GlobalExceptionHandler, String, CommonResult<?>> rejection) {
        return rejection;
    }

    private static MethodArgumentTypeMismatchException typeMismatch(String value) {
        return new MethodArgumentTypeMismatchException(value, Integer.class, "pageNo", parameter(),
                new NumberFormatException("For input string: \"" + value + "\""));
    }

    private static BeanPropertyBindingResult bindingFailure(String value) {
        BeanPropertyBindingResult result = new BeanPropertyBindingResult(new Object(), "req");
        result.addError(new FieldError("req", "pageNo", value, true, new String[]{"typeMismatch"}, null,
                "Failed to convert property value of type 'java.lang.String' to required type 'java.lang.Integer' "
                        + "for property 'pageNo'; For input string: \"" + value + "\""));
        return result;
    }

    private static MethodParameter parameter() {
        try {
            return new MethodParameter(Integer.class.getMethod("valueOf", String.class), 0);
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    private String serviceLogText() {
        return serviceLog.list.stream()
                .map(event -> event.getFormattedMessage() + "\n" + ThrowableProxyUtil.asString(event.getThrowableProxy()))
                .collect(Collectors.joining("\n"));
    }

    private static Logger handlerLogger() {
        return (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
    }

}
