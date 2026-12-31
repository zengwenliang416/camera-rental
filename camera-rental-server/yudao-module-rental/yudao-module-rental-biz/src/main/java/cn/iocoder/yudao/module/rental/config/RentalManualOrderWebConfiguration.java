package cn.iocoder.yudao.module.rental.config;

import cn.iocoder.yudao.framework.common.enums.WebFilterOrderEnum;
import jakarta.servlet.Filter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class RentalManualOrderWebConfiguration {

    private static final String CREATE_MANUAL_ORDER_URL = "/admin-api/rental/order/create-manual";

    @Bean
    public FilterRegistrationBean<RentalManualOrderHiddenFromLogsFilter> rentalManualOrderHiddenFromLogsFilter() {
        return createManualOrderFilter(new RentalManualOrderHiddenFromLogsFilter(),
                WebFilterOrderEnum.REQUEST_BODY_CACHE_FILTER - 1);
    }

    @Bean
    public FilterRegistrationBean<RentalStaffRequestBodyHiddenFromLogsFilter> rentalManualOrderBodyHiddenFromLogsFilter() {
        return createManualOrderFilter(new RentalStaffRequestBodyHiddenFromLogsFilter(),
                WebFilterOrderEnum.API_ENCRYPT_FILTER + 1);
    }

    private static <T extends Filter> FilterRegistrationBean<T> createManualOrderFilter(T filter, int order) {
        FilterRegistrationBean<T> registration = new FilterRegistrationBean<>(filter);
        registration.addUrlPatterns(CREATE_MANUAL_ORDER_URL);
        registration.setOrder(order);
        return registration;
    }

}
