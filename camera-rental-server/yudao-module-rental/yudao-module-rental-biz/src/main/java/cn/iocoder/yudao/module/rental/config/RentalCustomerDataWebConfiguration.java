package cn.iocoder.yudao.module.rental.config;

import cn.iocoder.yudao.framework.common.enums.WebFilterOrderEnum;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration(proxyBeanMethods = false)
public class RentalCustomerDataWebConfiguration {

    private static final List<String> CUSTOMER_DATA_URLS = List.of(
            "/admin-api/rental/address/parse",
            "/admin-api/rental/customer/suggest",
            "/admin-api/rental/order/create-manual",
            "/admin-api/rental/staff/offline/checkout",
            "/admin-api/rental/staff/offline/checkin",
            "/admin-api/rental/order/staff-page",
            "/admin-api/rental/order/staff-channel-page",
            "/admin-api/rental/xianyu/order/pending-ship/page",
            "/admin-api/rental/xianyu/order/page",
            "/app-api/rental/return-registration/verify",
            "/app-api/rental/return-registration/simple-submit",
            "/app-api/rental/return-registration/submit",
            "/app-api/rental/return-registration/upload-authorizations",
            "/rental/webhooks/kuaidi100/tracking/*");

    @Bean
    public FilterRegistrationBean<RentalCustomerDataHiddenFromLogsFilter> rentalCustomerDataHiddenFromLogsFilter() {
        FilterRegistrationBean<RentalCustomerDataHiddenFromLogsFilter> registration =
                new FilterRegistrationBean<>(new RentalCustomerDataHiddenFromLogsFilter());
        registration.setUrlPatterns(CUSTOMER_DATA_URLS);
        registration.setOrder(WebFilterOrderEnum.REQUEST_BODY_CACHE_FILTER - 1);
        return registration;
    }

}
