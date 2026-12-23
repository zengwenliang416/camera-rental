package cn.iocoder.yudao.module.rental.config;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

@Configuration(proxyBeanMethods = false)
public class RentalStaffOfflineWebConfiguration {

    private static final String STAFF_OFFLINE_URL_PATTERN = "/admin-api/rental/staff/*";

    @Bean
    public FilterRegistrationBean<RentalStaffRequestBodyHiddenFromLogsFilter> rentalStaffRequestBodyHiddenFromLogsFilter() {
        FilterRegistrationBean<RentalStaffRequestBodyHiddenFromLogsFilter> registration =
                new FilterRegistrationBean<>(new RentalStaffRequestBodyHiddenFromLogsFilter());
        registration.addUrlPatterns(STAFF_OFFLINE_URL_PATTERN);
        registration.setOrder(Ordered.LOWEST_PRECEDENCE - 1);
        return registration;
    }

}
