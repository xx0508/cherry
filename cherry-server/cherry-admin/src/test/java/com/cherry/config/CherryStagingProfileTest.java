package com.cherry.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * §12.3 staging profile 上下文加载验证：application-staging.yml 解析/绑定 + env 驱动占位全解析
 * + redis 缓存默认 + swagger 关 + ECS 结构化日志 + actuator 可观测面 + tracing 全采样。
 * flow tier（realmysql=true，本地 MySQL/Redis 192.168.100.109）。
 *
 * <p>{@link SeedPasswordGuard} 经 {@code @MockitoBean} 替换：本地库存种子 admin/admin123，
 * staging（同 prod）守种子密码会拒启 -> mock 避之；本测试验 staging <b>配置装配</b>，不验种子拒绝
 * （拒绝逻辑见 {@link SeedPasswordGuardTest}，@Profile 激活见其 reflection 断言）。
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("staging")
@EnabledIfSystemProperty(named = "cherry.test.realmysql", matches = "true")
class CherryStagingProfileTest {

    @MockitoBean
    SeedPasswordGuard seedPasswordGuard;

    @Autowired
    Environment environment;

    @DynamicPropertySource
    static void stagingEnv(DynamicPropertyRegistry registry) {
        // staging yml 全 env 驱动无默认 -> 测试显式提供（本地 infra 192.168.100.109，密码 123456）
        registry.add("DB_URL", () -> "jdbc:mysql://192.168.100.109:3306/cherry"
                + "?serverTimezone=UTC&useUnicode=true&characterEncoding=utf8&useSSL=false&allowPublicKeyRetrieval=true");
        registry.add("DB_USERNAME", () -> "root");
        registry.add("DB_PASSWORD", () -> "123456");
        registry.add("REDIS_HOST", () -> "192.168.100.109");
        registry.add("REDIS_PASSWORD", () -> "123456");
        registry.add("APP_SECRET_AES_KEY_V1", () -> "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=");
        registry.add("CHERRY_CORS_ALLOWED_ORIGINS", () -> "http://localhost:5173");
    }

    @Test
    void staging_loads_with_redis_cache_swagger_off_and_dev_observability() {
        // §4.4 staging 默认 redis（多实例 pre-prod，撤销即时性/nonce/幂等跨实例）
        assertThat(environment.getProperty("spring.cache.type")).isEqualTo("redis");
        // 安全态势同 prod：swagger 关（API 文档不暴露）
        assertThat(environment.getProperty("springdoc.swagger-ui.enabled", Boolean.class)).isFalse();
        assertThat(environment.getProperty("springdoc.api-docs.enabled", Boolean.class)).isFalse();
        // 可观测性同 dev：actuator 暴露 metrics/info（prod 仅 health,prometheus 减面）
        assertThat(environment.getProperty("management.endpoints.web.exposure.include"))
                .contains("metrics", "info", "health", "prometheus");
        assertThat(environment.getProperty("management.endpoint.health.show-details")).isEqualTo("always");
        // ECS 结构化日志（同 prod，验 prod 日志格式）
        assertThat(environment.getProperty("logging.structured.format.console")).isEqualTo("ecs");
        // tracing 全采样（staging 验链路/排查；prod=0.1 减量）
        assertThat(environment.getProperty("management.tracing.sampling.probability")).isEqualTo("1.0");
        // flyway baseline-on-migrate=true（staging 迭代容忍，prod=false）
        assertThat(environment.getProperty("spring.flyway.baseline-on-migrate", Boolean.class)).isTrue();
    }
}
