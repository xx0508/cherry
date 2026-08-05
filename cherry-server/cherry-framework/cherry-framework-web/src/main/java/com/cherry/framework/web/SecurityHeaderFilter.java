package com.cherry.framework.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 安全响应头（P1 -> framework-web，§6.1）。P1 经 Filter 兜底（无 Spring Security 链）；
 * P2 Spring Security 接管后由 {@code SecurityFilterChain} 的 {@code HeaderWriter} 覆盖，
 * 本 Filter 可退役或保留作非 security 链兜底（P2 决策）。
 *
 * <p>{@code X-XSS-Protection: 0}：关掉旧版浏览器 XSS Auditor（现代浏览器已弃、且可被利用），
 * XSS 防御交 CSP（P2 补 Content-Security-Policy）。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SecurityHeaderFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("X-Frame-Options", "DENY");
        response.setHeader("X-XSS-Protection", "0");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
        filterChain.doFilter(request, response);
    }
}
