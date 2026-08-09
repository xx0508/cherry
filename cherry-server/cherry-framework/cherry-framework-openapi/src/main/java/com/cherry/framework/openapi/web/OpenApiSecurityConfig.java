package com.cherry.framework.openapi.web;

import com.cherry.framework.api.AppCredentialPort;
import com.cherry.framework.api.OpenApiAuthPort;
import com.cherry.framework.core.ratelimit.RateLimiter;
import com.cherry.framework.openapi.CherryOpenApiProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.autoconfigure.AutoConfigureBefore;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

/**
 * 开放接口 SecurityFilterChain（P5 -> framework-openapi，§6.1/§6.4）。
 *
 * <p>{@code @Order(2)}（内网链 {@code @Order(1)} 之下、catch-all {@code LOWEST_PRECEDENCE} 之上），
 * {@code securityMatcher("/openapi/**")}。链序（§6.1）：
 * <pre>
 *   AppAuthFilter(HMAC+nonce+timestamp) -> AuthorizationFilter(OpenApiAuthorizationManager[sys_app_api]) -> OpenApiRateLimitFilter(per-app)
 * </pre>
 *
 * <p>无状态：CSRF disable + STATELESS（Bearer/HMAC 无 session）。app 鉴权无 SecurityContext（§6.4），
 * 授权经 {@link OpenApiAuthorizationManager} 非 {@code @PreAuthorize}。
 * 401（鉴权失败）由 {@link AppAuthFilter} 直接写；403（授权失败）由 accessDeniedHandler。
 *
 * <p><b>与 framework-security 互不依赖</b>（§3.1/§3.2）：本链自有 {@link AppAuthFilter}+
 * {@link OpenApiAuthorizationManager}+{@link OpenApiRateLimitFilter}，spring-security 类型走外部依赖；
 * 两条链靠 {@code @Order}+{@code RequestMatcher} 共存、编译期互不引用。
 */
@AutoConfigureBefore(name = "org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration")
@AutoConfiguration
@EnableConfigurationProperties(CherryOpenApiProperties.class)
public class OpenApiSecurityConfig {

    @Bean
    @org.springframework.core.annotation.Order(2)
    public SecurityFilterChain openApiChain(HttpSecurity http,
                                            AppCredentialPort appCredentialPort,
                                            OpenApiAuthPort openApiAuthPort,
                                            org.springframework.cache.CacheManager cacheManager,
                                            CherryOpenApiProperties properties,
                                            RateLimiter rateLimiter) throws Exception {
        http
            .securityMatcher("/openapi/**")
            .csrf(csrf -> csrf.disable())
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .addFilterBefore(new AppAuthFilter(appCredentialPort, cacheManager, properties), AuthorizationFilter.class)
            .addFilterAfter(new OpenApiRateLimitFilter(rateLimiter, properties), AuthorizationFilter.class)
            .authorizeHttpRequests(auth -> auth.anyRequest().access(new OpenApiAuthorizationManager(openApiAuthPort)))
            .exceptionHandling(eh -> eh
                .authenticationEntryPoint((req, resp, ex) -> writeJson(resp, HttpStatus.UNAUTHORIZED, 401, "未认证或鉴权失败"))
                .accessDeniedHandler((req, resp, ex) -> writeJson(resp, HttpStatus.FORBIDDEN, 403, "无权限访问该接口"))
            );
        return http.build();
    }

    private void writeJson(jakarta.servlet.http.HttpServletResponse resp, HttpStatus status, int code, String msg)
            throws java.io.IOException {
        resp.setStatus(status.value());
        resp.setContentType(MediaType.APPLICATION_JSON_VALUE);
        resp.setCharacterEncoding("UTF-8");
        resp.getWriter().write("{\"code\":" + code + ",\"msg\":\"" + msg + "\"}");
    }
}
