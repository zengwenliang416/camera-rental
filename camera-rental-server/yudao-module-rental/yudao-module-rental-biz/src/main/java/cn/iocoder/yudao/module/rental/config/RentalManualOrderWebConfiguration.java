package cn.iocoder.yudao.module.rental.config;

import cn.iocoder.yudao.framework.common.enums.WebFilterOrderEnum;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class RentalManualOrderWebConfiguration {

    private static final String CREATE_MANUAL_ORDER_URL = "/admin-api/rental/order/create-manual";

    @Bean
    public FilterRegistrationBean<RentalManualOrderHiddenFromLogsFilter> rentalManualOrderHiddenFromLogsFilter() {
        FilterRegistrationBean<RentalManualOrderHiddenFromLogsFilter> registration =
                new FilterRegistrationBean<>(new RentalManualOrderHiddenFromLogsFilter());
        registration.addUrlPatterns(CREATE_MANUAL_ORDER_URL);
        registration.setOrder(WebFilterOrderEnum.API_ENCRYPT_FILTER + 1);
        return registration;
    }

}
