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
 * Keeps the JSON body of the staff offline endpoints (it carries the customer phone) out of
 * {@code infra_api_error_log}. The framework's GlobalExceptionHandler stores the body of every request that
 * ends in a 500 by reading {@code request.getReader()} (ServletUtils.getBody → hutool JakartaServletUtil);
 * Spring MVC binds {@code @RequestBody} from {@code getInputStream()}, which this wrapper leaves untouched.
 */
public class RentalStaffRequestBodyHiddenFromLogsFilter extends OncePerRequestFilter {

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
