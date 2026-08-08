package com.cherry.framework.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 安全响应头（P1 -> framework-web，§6.1/§10/§15）。
 *
 * <p>固定头（无需配置、安全值恒定）：
 * <ul>
 *   <li>{@code X-Content-Type-Options: nosniff} -- MIME sniff 防护；</li>
 *   <li>{@code X-Frame-Options: DENY} -- 点击劫持（与 CSP {@code frame-ancestors} 双保险，旧浏览器兜底）；</li>
 *   <li>{@code X-XSS-Protection: 0} -- 关掉旧版浏览器 XSS Auditor（现代浏览器已弃、且可被利用），XSS 防御交 CSP；</li>
 *   <li>{@code Cache-Control: no-store} -- API 响应禁缓存（敏感数据不落磁盘/代理）；</li>
 *   <li>{@code Referrer-Policy: strict-origin-when-cross-origin}。</li>
 * </ul>
 *
 * <p>配置驱动头（{@code cherry.security-headers.*}，§15「具体策略与 prod 值须落地枚举」）：
 * <ul>
 *   <li>{@code content-security-policy} -- CSP；dev 宽松（swagger-ui 需 {@code 'unsafe-inline'/'unsafe-eval'} + {@code img data:}），
 *       prod 严（swagger 关、前端 HTML 由 nginx 托管另配 CSP）。缺省空 -> 不输出（向后兼容）；</li>
 *   <li>{@code strict-transport-security} -- HSTS；仅 prod 配（HTTPS 终止后生效），dev 不配（HTTP 下发 HSTS 困扰开发）。</li>
 * </ul>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SecurityHeaderFilter extends OncePerRequestFilter {

    private final String contentSecurityPolicy;
    private final String strictTransportSecurity;

    public SecurityHeaderFilter(
            @Value("${cherry.security-headers.content-security-policy:}") String contentSecurityPolicy,
            @Value("${cherry.security-headers.strict-transport-security:}") String strictTransportSecurity) {
        this.contentSecurityPolicy = contentSecurityPolicy;
        this.strictTransportSecurity = strictTransportSecurity;
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("X-Frame-Options", "DENY");
        response.setHeader("X-XSS-Protection", "0");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
        if (!contentSecurityPolicy.isBlank()) {
            response.setHeader("Content-Security-Policy", contentSecurityPolicy);
        }
        if (!strictTransportSecurity.isBlank()) {
            response.setHeader("Strict-Transport-Security", strictTransportSecurity);
        }
        filterChain.doFilter(request, response);
    }
}
