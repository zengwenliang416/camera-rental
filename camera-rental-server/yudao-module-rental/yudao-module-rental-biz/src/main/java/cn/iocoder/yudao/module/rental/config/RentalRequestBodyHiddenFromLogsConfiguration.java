package cn.iocoder.yudao.module.rental.config;

import cn.iocoder.yudao.framework.common.enums.WebFilterOrderEnum;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class RentalRequestBodyHiddenFromLogsConfiguration {

    private static final String STAFF_OFFLINE_URL_PATTERN = "/admin-api/rental/staff/*";

    @Bean
    public FilterRegistrationBean<RentalRequestBodyHiddenFromLogsFilter> rentalRequestBodyHiddenFromLogsFilter() {
        FilterRegistrationBean<RentalRequestBodyHiddenFromLogsFilter> registration =
                new FilterRegistrationBean<>(new RentalRequestBodyHiddenFromLogsFilter());
        registration.addUrlPatterns(STAFF_OFFLINE_URL_PATTERN);
        registration.setOrder(WebFilterOrderEnum.API_ENCRYPT_FILTER + 1);
        return registration;
    }

}
