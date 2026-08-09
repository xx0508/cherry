package com.cherry.framework.web.crypto;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.autoconfigure.AutoConfiguration;

/**
 * 业务报文加密装配（P9 §7）。
 *
 * <p>{@code @ConditionalOnProperty(cherry.crypto.enabled=true)}：关闭即不装配（{@link CryptoService}、
 * {@link DecryptRequestBodyAdvice}、{@link CryptoResponseFilter} 全不注册），全链路明文透传、零开销（§7）。
 *
 * <p><b>filter order=0</b>：位于 Spring Security（{@code SecurityProperties.DEFAULT_FILTER_ORDER=-100}）之后、
 * DispatcherServlet 之前。security 401/403 短路（不调 {@code chain.doFilter}）-> 本 filter 不运行 -> 401/403
 * 明文 ProblemDetail（§7）；业务响应经 DispatcherServlet -> 正常加密。
 */
@AutoConfiguration
@ConditionalOnProperty(prefix = "cherry.crypto", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(CryptoProperties.class)
public class CryptoConfig {

    /** 加密 filter 顺序：security(-100) 之后、servlet 之前。 */
    static final int CRYPTO_FILTER_ORDER = 0;

    @Bean
    public CryptoService cryptoService(CryptoProperties properties) {
        return new CryptoService(properties);
    }

    @Bean
    public DecryptRequestBodyAdvice decryptRequestBodyAdvice(CryptoService cryptoService) {
        return new DecryptRequestBodyAdvice(cryptoService);
    }

    @Bean
    public FilterRegistrationBean<CryptoResponseFilter> cryptoResponseFilterRegistration(CryptoService cryptoService) {
        FilterRegistrationBean<CryptoResponseFilter> registration = new FilterRegistrationBean<>(new CryptoResponseFilter(cryptoService));
        registration.setOrder(CRYPTO_FILTER_ORDER);
        registration.addUrlPatterns("/*");
        registration.setName("cryptoResponseFilter");
        return registration;
    }
}
