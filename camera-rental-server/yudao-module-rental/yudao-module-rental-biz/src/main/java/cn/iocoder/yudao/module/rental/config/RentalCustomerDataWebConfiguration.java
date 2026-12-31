package cn.iocoder.yudao.module.rental.config;

import cn.iocoder.yudao.framework.common.enums.WebFilterOrderEnum;
import jakarta.servlet.Filter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration(proxyBeanMethods = false)
public class RentalCustomerDataWebConfiguration {

    private static final List<String> CUSTOMER_DATA_URLS = List.of(
            "/admin-api/rental/order/create-manual");

    @Bean
    public FilterRegistrationBean<RentalCustomerDataHiddenFromLogsFilter> rentalCustomerDataHiddenFromLogsFilter() {
        return customerDataFilter(new RentalCustomerDataHiddenFromLogsFilter(),
                WebFilterOrderEnum.REQUEST_BODY_CACHE_FILTER - 1);
    }

    @Bean
    public FilterRegistrationBean<RentalStaffRequestBodyHiddenFromLogsFilter> rentalManualOrderBodyHiddenFromLogsFilter() {
        return customerDataFilter(new RentalStaffRequestBodyHiddenFromLogsFilter(),
                WebFilterOrderEnum.API_ENCRYPT_FILTER + 1);
    }

    private static <T extends Filter> FilterRegistrationBean<T> customerDataFilter(T filter, int order) {
        FilterRegistrationBean<T> registration = new FilterRegistrationBean<>(filter);
        registration.setUrlPatterns(CUSTOMER_DATA_URLS);
        registration.setOrder(order);
        return registration;
    }

}
