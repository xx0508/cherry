package com.cherry.config;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.micrometer.metrics.autoconfigure.MeterRegistryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * §10.1 可观测性指标 seam（P10）。
 *
 * <p>基础指标（JVM/HTTP/HikariCP/缓存命中）经 actuator 暴露；<b>Prometheus registry 为可选 seam</b>
 * （PLAN §10.1：{@code @ConditionalOnClass(PrometheusMeterRegistry)}，引入 {@code micrometer-registry-prometheus}
 * 即激活，不引则不装配）。Boot 4.1 把 micrometer auto-config 拆进 {@code spring-boot-micrometer-metrics}
 * 模块（经 {@code spring-boot-starter-actuator} 传递引入），{@code micrometer-registry-prometheus} 在 classpath
 * 时 Boot 自动装配 {@code PrometheusMeterRegistry} + {@code /actuator/prometheus} 抓取端点；本配置仅补
 * <b>公共标签</b>（{@code application}），使所有 meter 携带应用名，便于多服务聚合时按应用维度筛选。
 *
 * <p>{@link MeterRegistryCustomizer} 泛化到 {@link MeterRegistry} 基类 -> 对任意 registry（含 Prometheus）
 * 生效；{@code application} 标签取自 {@code spring.application.name}（缺省 {@code cherry}）。
 * 指标端点暴露经 {@code management.endpoints.web.exposure.include}（application*.yml）管控，prod 不裸露公网
 * （nginx 不反代 /actuator，仅内网/抓取器可达，§10.1）。
 */
@Configuration
public class CherryMetricsConfiguration {

    /**
     * 公共标签：所有 meter 携 {@code application=<name>}（§10.1 指标聚合按应用维度筛选）。
     * <p>泛化 {@code <MeterRegistry>} -> Prometheus/其他 registry 均生效。
     */
    @Bean
    MeterRegistryCustomizer<MeterRegistry> commonMetricsTags(
            @Value("${spring.application.name:cherry}") String applicationName) {
        return registry -> registry.config().commonTags("application", applicationName);
    }
}
