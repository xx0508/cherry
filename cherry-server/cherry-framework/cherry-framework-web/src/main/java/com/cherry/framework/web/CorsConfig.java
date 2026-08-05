package com.cherry.framework.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.lang.NonNull;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * CORS 配置（P1 -> framework-web，§6.1）。
 *
 * <p>P1 dev 便利全开（{@code allowedOriginPatterns("*")}+credentials 兼容）；P2 收敛为
 * {@code cherry.web.cors.allowed-origins} 配置驱动 + prod 白名单（§6.1）。
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    @Override
    public void addCorsMappings(@NonNull CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOriginPatterns("*")
                .allowedMethods("*")
                .allowedHeaders("*")
                .allowCredentials(true)
                .maxAge(3600);
    }
}
