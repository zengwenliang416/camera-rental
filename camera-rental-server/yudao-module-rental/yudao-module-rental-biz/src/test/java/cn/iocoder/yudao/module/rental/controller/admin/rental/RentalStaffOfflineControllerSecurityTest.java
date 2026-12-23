package cn.iocoder.yudao.module.rental.controller.admin.rental;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.module.rental.controller.admin.rental.vo.RentalStaffOfflineVO.CheckoutRequest;
import jakarta.validation.Constraint;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RentalStaffOfflineControllerSecurityTest {

    @Test
    void everyEndpointChecksDevicePermissionAndKeepsBodiesOutOfTheAccessLog() {
        List<Method> endpoints = Arrays.stream(RentalStaffOfflineController.class.getDeclaredMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers()))
                .filter(method -> AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class))
                .toList();

        assertThat(endpoints).hasSize(10);
        for (Method endpoint : endpoints) {
            String permission = endpoint.isAnnotationPresent(GetMapping.class)
                    ? "rental:device:query" : "rental:device:assign";
            assertThat(endpoint.getAnnotation(PreAuthorize.class))
                    .as(endpoint.getName())
                    .isNotNull()
                    .extracting(PreAuthorize::value)
                    .isEqualTo("@ss.hasPermission('" + permission + "')");
            ApiAccessLog accessLog = endpoint.getAnnotation(ApiAccessLog.class);
            assertThat(accessLog).as(endpoint.getName()).isNotNull();
            assertThat(accessLog.requestEnable()).as(endpoint.getName()).isFalse();
            assertThat(accessLog.responseEnable()).as(endpoint.getName()).isFalse();
        }
    }

    @Test
    void customerFieldsCarryNoBeanValidationConstraintThatWouldLogTheRejectedValue() throws NoSuchFieldException {
        for (String name : List.of("customerMobile", "customerName")) {
            Field field = CheckoutRequest.class.getDeclaredField(name);
            for (Annotation annotation : field.getAnnotations()) {
                assertThat(annotation.annotationType().isAnnotationPresent(Constraint.class))
                        .as(name + " @" + annotation.annotationType().getSimpleName())
                        .isFalse();
            }
        }
    }

}
