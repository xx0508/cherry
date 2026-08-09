package com.cherry.framework.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * CORS 配置（P1 -> framework-web，§6.1/§15）。
 *
 * <p>配置驱动 {@code cherry.web.cors.allowed-origins}（逗号分隔）：
 * <ul>
 *   <li>dev 默认 {@code *}（本地便利；{@code allowCredentials=true} 故用 {@code allowedOriginPattern}，
 *       {@code allowedOrigins("*")+credentials} 不合规）；</li>
 *   <li>prod 须显式白名单 -- {@code application-prod.yml} 经 env {@code CHERRY_CORS_ALLOWED_ORIGINS}
 *       注入、无默认占位 -> env 未配即启动失败 = prod 守卫（§15「部署期核对」升级为启动期强制）。</li>
 * </ul>
 *
 * <p>提供 {@link CorsConfigurationSource} 供 Spring Security {@code http.cors(withDefaults())} 在过滤器链
 * 处理 CORS 预检（security 链先于 DispatcherServlet；未接入则跨源 OPTIONS 预检被 authenticated 拦 401）。
 */
@AutoConfiguration
public class CorsConfig {

    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${cherry.web.cors.allowed-origins:*}") String allowedOrigins) {
        CorsConfiguration config = new CorsConfiguration();
        for (String origin : allowedOrigins.split("\\s*,\\s*")) {
            if (!origin.isBlank()) {
                config.addAllowedOriginPattern(origin);
            }
        }
        config.addAllowedMethod(CorsConfiguration.ALL);
        config.addAllowedHeader(CorsConfiguration.ALL);
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
