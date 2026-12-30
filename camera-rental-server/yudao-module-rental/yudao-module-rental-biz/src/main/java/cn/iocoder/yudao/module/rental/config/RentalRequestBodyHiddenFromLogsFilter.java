package cn.iocoder.yudao.module.rental.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;

/**
 * The framework's ApiAccessLogFilter and GlobalExceptionHandler read the request body through
 * {@code request.getReader()} (ServletUtils.getBody → hutool JakartaServletUtil) and store it in
 * {@code infra_api_access_log} and {@code infra_api_error_log}. ApiAccessLogFilter stores it even for a request
 * rejected before reaching a controller (expired token, not logged in), where
 * {@code @ApiAccessLog(requestEnable = false)} is never consulted; GlobalExceptionHandler stores it for every
 * request that ends in a 500. Spring MVC binds {@code @RequestBody} from {@code getInputStream()}, not
 * {@code getReader()}.
 */
public class RentalRequestBodyHiddenFromLogsFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        chain.doFilter(new HttpServletRequestWrapper(request) {
            @Override
            public BufferedReader getReader() {
                return new BufferedReader(new StringReader(""));
            }
        }, response);
    }

}
