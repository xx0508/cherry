package com.cherry.framework.core.config;

import com.cherry.framework.core.async.ContextCopyTaskDecorator;
import org.springframework.boot.task.SimpleAsyncTaskExecutorCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 异步执行器配置（§3.3/§11）。虚拟线程 {@code applicationTaskExecutor}（spring.threads.virtual.enabled=true
 * -> SimpleAsyncTaskExecutor）注入 {@link ContextCopyTaskDecorator}，传播 MDC（traceId/spanId）
 * + UserContextHolder + TenantContextHolder 至 {@code @Async} / 虚拟线程子任务。
 */
@Configuration
public class AsyncConfig {

    @Bean
    SimpleAsyncTaskExecutorCustomizer contextPropagatingAsyncCustomizer() {
        return executor -> executor.setTaskDecorator(new ContextCopyTaskDecorator());
    }
}
