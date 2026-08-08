package com.cherry.config;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * §10.4 出站调用经 Resilience4j 装饰（熔断/重试/限时/隔离）。
 *
 * <p>出站消费方注入本 gateway 即获 {@code cherry-default} 实例装饰（{@code @CircuitBreaker}+{@code @Retry}
 * AOP aspect 由 {@code resilience4j-spring-boot3} 装配）。{@link RestClient} 超时经
 * {@link CherryResilienceConfig}（不裸调无超时客户端，§10.4）。
 *
 * <p>v1 无真实出站服务消费；本类提供装饰就绪模板 -- 接入出站服务时直接注入调用即获熔断/重试保护，
 * 无须消费方逐处手补装饰注解。{@code @Retry} 仅对 {@code IOException}/{@code TimeoutException}/
 * {@code ResourceAccessException}（连接级失败）重试，不对 HTTP 4xx/5xx 重试（业务错误不重试）。
 */
@Component
public class CherryOutboundGateway {

    private final RestClient restClient;

    public CherryOutboundGateway(RestClient cherryRestClient) {
        this.restClient = cherryRestClient;
    }

    @CircuitBreaker(name = "cherry-default")
    @Retry(name = "cherry-default")
    public ResponseEntity<String> get(String url) {
        return restClient.get().uri(url).retrieve().toEntity(String.class);
    }
}
