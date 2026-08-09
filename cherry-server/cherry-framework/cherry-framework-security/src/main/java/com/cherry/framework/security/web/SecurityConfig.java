package com.cherry.framework.security.web;

import com.cherry.framework.api.UserSessionPort;
import com.cherry.framework.core.ratelimit.RateLimiter;
import com.cherry.framework.security.CherrySecurityProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.autoconfigure.AutoConfigureBefore;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

/**
 * 双 SecurityFilterChain（§6.1/§6.3）：
 * <ul>
 *   <li>内网链 {@code @Order(1)}：matcher /auth/**, /system/**, /monitor/**；挂 {@link RateLimitFilter}（先、per-IP 限流）
 *       + {@link TokenAuthFilter}；/auth/login, /auth/captcha, /auth/refresh permitAll，其余 authenticated；401/403/429 JSON。</li>
 *   <li>catch-all 链 {@code @Order(LOWEST_PRECEDENCE)}：matcher /**；actuator/error/docs permitAll，其余 denyAll（deny-by-default）。</li>
 * </ul>
 *
 * <p>无状态：CSRF disable（Bearer；refresh cookie 以 SameSite=STRICT 缓解 CSRF，P2b 再硬化）、STATELESS。
 * 超管短路（§6.2）属授权层、P2b @PreAuthorize 落地；P2a 内网链仅 authenticated。
 */
@AutoConfigureBefore(name = "org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration")
@AutoConfiguration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties(CherrySecurityProperties.class)
public class SecurityConfig {

    /** 内网链：token 认证 + 授权（P2b 加 @PreAuthorize） */
    @Bean
    @org.springframework.core.annotation.Order(1)
    public SecurityFilterChain intranetChain(HttpSecurity http, UserSessionPort userSessionPort,
                                             RateLimiter rateLimiter, CherrySecurityProperties properties) throws Exception {
        http
            .securityMatcher("/auth/**", "/system/**", "/monitor/**")
            .csrf(csrf -> csrf.disable())
            // §6.1/§15 CORS：经 CorsConfigurationSource（framework-web CorsConfig 提供）处理跨源预检；
            // 未接入则跨源 OPTIONS 预检被 authenticated 拦 401。withDefaults 无 source 时 no-op（安全）。
            .cors(Customizer.withDefaults())
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .addFilterBefore(new TokenAuthFilter(userSessionPort), AuthorizationFilter.class)
            // §10.1 结构化日志 userId/tenantId（P10）：TokenAuthFilter 命中并推 UserContextHolder 后，
            // MdcUserContextFilter 写 MDC（请求处理期日志携操作者），finally 清理防虚拟线程泄漏。
            .addFilterAfter(new MdcUserContextFilter(), TokenAuthFilter.class)
            // 限流先于认证（§6.3 P2b-2）：/auth/login|captcha|refresh per-IP 令牌桶，超限 429、loopback 豁免
            .addFilterBefore(new RateLimitFilter(rateLimiter, properties.getRateLimit()), TokenAuthFilter.class)
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/auth/login", "/auth/captcha", "/auth/refresh").permitAll()
                .anyRequest().authenticated()
            )
            .exceptionHandling(eh -> eh
                .authenticationEntryPoint((req, resp, ex) -> writeJson(resp, HttpStatus.UNAUTHORIZED, 401, "未认证或 token 失效"))
                .accessDeniedHandler((req, resp, ex) -> writeJson(resp, HttpStatus.FORBIDDEN, 403, "无权限"))
            );
        return http.build();
    }

    /** catch-all 链：deny-by-default（actuator/error/docs 放行；余 denyAll，§6.1） */
    @Bean
    @org.springframework.core.annotation.Order(Ordered.LOWEST_PRECEDENCE)
    public SecurityFilterChain catchAllChain(HttpSecurity http) throws Exception {
        http
            .securityMatcher("/**")
            .csrf(csrf -> csrf.disable())
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/actuator/**", "/error", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                .anyRequest().denyAll()
            );
        return http.build();
    }

    private void writeJson(jakarta.servlet.http.HttpServletResponse resp, HttpStatus status, int code, String msg) throws java.io.IOException {
        resp.setStatus(status.value());
        resp.setContentType(MediaType.APPLICATION_JSON_VALUE);
        resp.setCharacterEncoding("UTF-8");
        resp.getWriter().write("{\"code\":" + code + ",\"msg\":\"" + msg + "\"}");
    }
}
