package com.cherry.framework.core.config;

import com.cherry.framework.core.async.ContextCopyTaskDecorator;
import org.springframework.boot.task.SimpleAsyncTaskExecutorCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * 异步执行器配置（§3.3/§11）。虚拟线程 {@code applicationTaskExecutor}（spring.threads.virtual.enabled=true
 * -> SimpleAsyncTaskExecutor）注入 {@link ContextCopyTaskDecorator}，传播 MDC（traceId/spanId）
 * + UserContextHolder + TenantContextHolder 至 {@code @Async} / 虚拟线程子任务。
 *
 * <p>{@link EnableAsync} 激活 {@code @Async}（{@code AsyncAnnotationBeanPostProcessor}），P4 oper_log/logininfor
 * listener 异步落库（best-effort，§3 framework-log）。listener 不依赖隐式传播、从事件自携带上下文重建
 * （{@code runAsTenant}+{@code UserContextHolder}，§16）；装饰器传播为兜底、被事件上下文覆盖。
 */
@AutoConfiguration
@EnableAsync
public class AsyncConfig {

    @Bean
    SimpleAsyncTaskExecutorCustomizer contextPropagatingAsyncCustomizer() {
        return executor -> executor.setTaskDecorator(new ContextCopyTaskDecorator());
    }
}
