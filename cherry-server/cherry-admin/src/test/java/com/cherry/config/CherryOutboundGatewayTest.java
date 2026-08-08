package com.cherry.config;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * §10.4 Resilience4j 装饰 wiring 验证（alignment 偏差 #2 收口）。
 *
 * <p>验证 {@link CherryOutboundGateway#get} 上的 {@code @Retry}+{@code @CircuitBreaker} AOP aspect 真实接线：
 * 连接级失败（{@code ResourceAccessException} 属 retry-exceptions）触发重试至 max-attempts=3，
 * 且 {@code cherry-default} 熔断器记录失败调用。证明装饰 wiring 就位（非仅 config 配置）。
 *
 * <p>smoke tier（H2、{@code realmysql=false}，CI 跑）：{@code @MockitoBean} 替换 cherryRestClient，
 * mock 链式抛 {@code ResourceAccessException} -> gateway.get() 经 @Retry 重试 3 次后抛出。
 * doReturn/doThrow（非 when().thenReturn）规避 RestClient 链式泛型通配符 CAP 不匹配。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@EnabledIfSystemProperty(named = "cherry.test.realmysql", matches = "false")
class CherryOutboundGatewayTest {

    @DynamicPropertySource
    static void h2(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> "jdbc:h2:mem:cherry-gw;MODE=MySQL;DB_CLOSE_DELAY=-1");
        r.add("spring.datasource.username", () -> "sa");
        r.add("spring.datasource.password", () -> "");
        r.add("spring.datasource.driver-class-name", () -> "org.h2.Driver");
        r.add("spring.datasource.hikari.connection-init-sql", () -> "SELECT 1");
        r.add("spring.flyway.enabled", () -> "false");
        r.add("management.health.redis.enabled", () -> "false");
    }

    @MockitoBean
    RestClient cherryRestClient;

    @Autowired
    CherryOutboundGateway gateway;

    @Autowired
    CircuitBreakerRegistry circuitBreakerRegistry;

    @SuppressWarnings("unchecked")
    @Test
    void retry_and_circuitbreaker_decorate_outbound_call() {
        RestClient.RequestHeadersUriSpec<?> uriSpec = mock(RestClient.RequestHeadersUriSpec.class);
        RestClient.ResponseSpec responseSpec = mock(RestClient.ResponseSpec.class);
        doReturn(uriSpec).when(cherryRestClient).get();
        doReturn(uriSpec).when(uriSpec).uri(anyString());
        doReturn(responseSpec).when(uriSpec).retrieve();
        doThrow(new ResourceAccessException("conn refused")).when(responseSpec).toEntity(String.class);

        assertThatThrownBy(() -> gateway.get("http://example.com/x"))
                .isInstanceOf(ResourceAccessException.class);

        // @Retry max-attempts=3：cherryRestClient.get() 被调 3 次（1 首次 + 2 重试）
        verify(cherryRestClient, times(3)).get();
        // @CircuitBreaker cherry-default 记录失败调用（aspect 接线证明；minimum-number-of-calls=5 故未 open）
        assertThat(circuitBreakerRegistry.circuitBreaker("cherry-default").getMetrics().getNumberOfFailedCalls())
                .isGreaterThanOrEqualTo(1);
    }
}
