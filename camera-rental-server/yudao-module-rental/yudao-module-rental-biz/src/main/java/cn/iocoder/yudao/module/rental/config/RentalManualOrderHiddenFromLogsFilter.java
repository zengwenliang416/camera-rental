package cn.iocoder.yudao.module.rental.config;

import cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

public class RentalManualOrderHiddenFromLogsFilter extends RentalStaffRequestBodyHiddenFromLogsFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        WebFrameworkUtils.hideExceptionMessage(request);
        super.doFilterInternal(request, response, chain);
    }

}
