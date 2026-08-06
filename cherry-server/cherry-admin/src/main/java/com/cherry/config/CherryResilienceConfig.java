package com.cherry.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

/**
 * §10.4 出站弹性与容错地基（P3b）。
 *
 * <ul>
 *   <li><b>Resilience4j</b>（熔断/限时/重试/隔离）：经 {@code resilience4j-spring-boot3} auto-config 装配
 *       {@code cherry-default} 实例（{@code application-dev.yml} 配置 {@code resilience4j.circuitbreaker/
 *       timelimiter/retry/bulkhead.instances.cherry-default.*}）。出站调用装饰 wiring（{@code RestClientCustomizer}
 *       挂 CircuitBreaker/Retry/TimeLimiter）待 {@code spring-boot-starter-restclient} 接入后挂；当前提供
 *       超时就绪的出站 RestClient 供未来出站服务注入。</li>
 *   <li><b>出站 RestClient 超时</b>（§10.4 "不裸调无超时的客户端"）：默认值 + 可配置
 *       （{@code spring.http.clients.connect-timeout/read-timeout}）。
 *       <p>⚠ Boot 4.1 把 {@code RestClientAutoConfiguration} 拆进独立模块 {@code spring-boot-restclient}，
 *       本地离线仓库未引使 -> {@code RestClient.Builder} bean 不装配、Boot 的 {@code spring.http.clients.*}
 *       auto-bind 不生效。故本配置直读 {@code spring.http.clients.*} 经 {@code @Value} 显式施加：
 *       {@link JdkClientHttpRequestFactory} 基于 JDK {@code java.net.http.HttpClient}（零额外依赖、Spring7 推荐、非 deprecated），
 *       connect 超时在 HttpClient 上、read 超时在 factory 上。引使 {@code spring-boot-starter-restclient} 后
 *       可切回 Boot auto-config（删除本 bean、由 auto-config 注入带超时的 RestClient.Builder）。</li>
 * </ul>
 */
@Configuration
public class CherryResilienceConfig {

    /** 出站 RestClient（超时就绪，§10.4；超时经 spring.http.clients.* 可配） */
    @Bean
    RestClient cherryRestClient(
            @Value("${spring.http.clients.connect-timeout:5s}") Duration connectTimeout,
            @Value("${spring.http.clients.read-timeout:10s}") Duration readTimeout) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(readTimeout);
        return RestClient.builder()
                .requestFactory(factory)
                .build();
    }
}
