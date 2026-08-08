package com.cherry;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.micrometer.tracing.Tracer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P0 地基 smoke 测试（§14 checkpoint：boot + /actuator/health UP + 三库 auto-config）。
 *
 * <p>Boot 4.1 移除 TestRestTemplate/@AutoConfigureMockMvc，改用 Spring Framework {@link RestClient}（spring-web）。
 * H2（@DynamicPropertySource 最高优先级覆盖 dev datasource）+ 关 Flyway（smoke 不验迁移），
 * 无需 MySQL/Docker 即验 Boot 4.1 下 springdoc/micrometer-tracing/resilience4j 自动配置兼容性（Task #10/#11/#12）。
 *
 * <p>测试分阶（§15）：smoke 属「无 infra」阶（H2 datasource + FlexGlobalConfig 静态 dbType=H2），
 * 与真实 MySQL 集成测试（cherry.test.realmysql=true，dbType=MYSQL）经 @EnabledIfSystemProperty 互斥分仓。
 * 二者共 JVM 会致 FlexGlobalConfig 静态 dbType 被 H2 污染 -> DataScopeDialect（按 MYSQL 注册）被绕过
 * （dialectMap[H2] 缺省回退 CommonsDialectImpl，§5.4）；分仓后 MySQL 阶 dbType 恒 MYSQL，dialect 生效。
 * CI（§12/P8）欲两阶并跑：两次 mvn 调用（-Dcherry.test.realmysql=false / true），即天然 fork 隔离。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfSystemProperty(named = "cherry.test.realmysql", matches = "false")
class ApplicationSmokeTest {

    @DynamicPropertySource
    static void h2(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> "jdbc:h2:mem:cherry;MODE=MySQL;DB_CLOSE_DELAY=-1");
        r.add("spring.datasource.username", () -> "sa");
        r.add("spring.datasource.password", () -> "");
        r.add("spring.datasource.driver-class-name", () -> "org.h2.Driver");
        r.add("spring.datasource.hikari.connection-init-sql", () -> "SELECT 1");  // H2 不认 SET time_zone（dev MySQL 专用），smoke 覆盖为 no-op
        r.add("spring.flyway.enabled", () -> "false");   // smoke 不验迁移（Testcontainers 验真 MySQL 迁移）
        // smoke 无 infra（H2）：redis 健康指示器在 caffeine 模式下 ping dev 配置的 redis（无 REDIS_PASSWORD -> NOAUTH -> DOWN），
        // 拖垮整体 /actuator/health UP 断言；smoke 不验 redis（springdoc/tracing/resilience4j 三库 auto-config），关其健康指示器。
        r.add("management.health.redis.enabled", () -> "false");
    }

    @LocalServerPort
    int port;

    @Autowired(required = false)
    Tracer tracer;

    @Autowired(required = false)
    CircuitBreakerRegistry circuitBreakerRegistry;

    private RestClient client;

    @BeforeEach
    void setUp() {
        client = RestClient.builder().baseUrl("http://localhost:" + port).build();
    }

    @Test
    void context_loads() {
        assertThat(client).isNotNull();
    }

    @Test
    void actuator_health_up() {
        ResponseEntity<Map> health = client.get().uri("/actuator/health").retrieve().toEntity(Map.class);
        assertThat(health.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(health.getBody()).isNotNull();
        assertThat(health.getBody().get("status")).isEqualTo("UP");
    }

    @Test
    void actuator_readiness_probe_up() {
        ResponseEntity<Map> probe = client.get().uri("/actuator/health/readiness").retrieve().toEntity(Map.class);
        assertThat(probe.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(probe.getBody().get("status")).isEqualTo("UP");
    }

    /** §10.1 Prometheus 指标 seam（P10）：micrometer-registry-prometheus 在场 -> /actuator/prometheus
     *  抓取端点经 Boot auto-config 暴露；返回 Prometheus 文本格式含 JVM meter + 公共标签 application。 */
    @Test
    void actuator_prometheus_exposed() {
        ResponseEntity<String> prom = client.get().uri("/actuator/prometheus").retrieve().toEntity(String.class);
        assertThat(prom.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(prom.getBody()).isNotNull();
        // JVM meter 存在（micrometer-core 自动绑定的 JVM 指标）
        assertThat(prom.getBody()).contains("jvm_");
        // 公共标签 application（CherryMetricsConfiguration commonMetricsTags，取 spring.application.name）
        assertThat(prom.getBody()).contains("application=\"cherry-admin\"");
    }

    /** §10.1 指标明细端点（P10）：/actuator/metrics 列出可用 meter（JVM/HTTP/HikariCP 等） */
    @Test
    void actuator_metrics_exposed() {
        ResponseEntity<Map> metrics = client.get().uri("/actuator/metrics").retrieve().toEntity(Map.class);
        assertThat(metrics.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(metrics.getBody()).isNotNull();
        assertThat(metrics.getBody().get("names")).as("meter 名单").isNotNull();
    }

    /** Task #11：micrometer-tracing-bridge-otel 自动配置 Tracer（请求期填 MDC traceId/spanId）
     *  P0 checkpoint「logs contain traceId」：不仅断言 bean 存在，且实造 span 验证 OTel SDK 真实 + MDC 桥接填充 traceId */
    @Test
    void tracing_auto_configured() {
        assertThat(tracer).as("micrometer-tracing-bridge-otel Tracer bean").isNotNull();

        io.micrometer.tracing.Span span = tracer.nextSpan().name("p0-trace-check").start();
        try (io.micrometer.tracing.Tracer.SpanInScope scope = tracer.withSpan(span)) {
            // OTel SDK 应为真实 span（非 no-op），traceId 为 32 位 hex
            assertThat(span.context().traceId())
                    .as("span.traceId 真实（OTel SDK 非 no-op）")
                    .isNotBlank()
                    .hasSize(32);
            // MDC 桥接（Slf4jCurrentTraceContextEventListener）应将 traceId 写入 MDC
            assertThat(org.slf4j.MDC.get("traceId"))
                    .as("MDC traceId 在 span 活跃期被填充")
                    .isEqualTo(span.context().traceId());
        } finally {
            span.end();
        }
    }

    /** Task #12：resilience4j 2.x 自动配置 CircuitBreakerRegistry */
    @Test
    void resilience4j_auto_configured() {
        assertThat(circuitBreakerRegistry).as("resilience4j CircuitBreakerRegistry bean").isNotNull();
    }

    /** Task #10：springdoc 2.8.6 Boot4 兼容（/v3/api-docs 响应 OpenAPI JSON） */
    @Test
    void springdoc_api_docs_responds() {
        ResponseEntity<String> docs = client.get().uri("/v3/api-docs").retrieve().toEntity(String.class);
        assertThat(docs.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(docs.getBody()).contains("\"openapi\"");
    }

    /** 4xx/5xx 不抛（保留状态码供断言），供 deny-by-default/认证失败类断言复用：
     *  RestClient.retrieve() 默认对 4xx/5xx 抛 HttpClient/ServerErrorException，覆写为 no-op 才能拿到 ResponseEntity。 */
    private ResponseEntity<String> getAllowingError(String uri) {
        return client.get().uri(uri)
                .retrieve()
                .onStatus(s -> s.isError(), (req, res) -> { })
                .toEntity(String.class);
    }

    /** §11 #1 三 SecurityFilterChain 隔离共存（§6.1）：openApiChain(@Order 2, /openapi/**) 缺 HMAC 头 ->
     *  AppAuthFilter 短路写 401（无 DB 查询，H2 smoke 安全）。证明开放接口链独立于内网链。 */
    @Test
    void openapi_chain_rejects_without_hmac_401() {
        ResponseEntity<String> resp = getAllowingError("/openapi/ping");
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    /** §11 #1 内网链（@Order 1, /auth/**, /system/**, /monitor/**）：/auth/userInfo 需认证，
     *  无 Bearer 头 -> authenticationEntryPoint 401。证明内网链独立于开放接口链。 */
    @Test
    void intranet_chain_rejects_without_token_401() {
        ResponseEntity<String> resp = getAllowingError("/auth/userInfo");
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    /** §11 #1 catch-all 链（@Order LOWEST_PRECEDENCE, /**）：/unknown 命中 denyAll（actuator/error/docs 之外），
     *  deny-by-default -> 403。证明三链按 @Order+matcher 顺序匹配，未匹配路径兜底拒绝而非 404 透传应用。 */
    @Test
    void catchall_chain_deny_by_default_403() {
        ResponseEntity<String> resp = getAllowingError("/unknown");
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }
}
