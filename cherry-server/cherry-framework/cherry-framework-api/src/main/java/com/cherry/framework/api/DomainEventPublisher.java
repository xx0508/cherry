package com.cherry.framework.api;

/**
 * 领域事件发布端口（P1 -> framework-api，§3.1/§3 framework-log）。
 *
 * <p>跨切面模块（core/datascope/log）经此发布领域事件、不直接耦合 Spring 事件 API；
 * Spring 适配（委托 {@code ApplicationEventPublisher}）落 framework-web（{@code SpringDomainEventPublisher}），
 * listener 端（cherry-system oper_log 等，P4）用 {@code @EventListener} 接收。
 *
 * <p>事件对象由 producer 定义、**自携带 tenantId/userId 等上下文**（请求线程发布时捕获），
 * listener 异步落库前据此重建上下文（{@code TenantContextHolder.runAsTenant}+{@code UserContextHolder}），
 * 不依赖 {@code @Async} 隐式传播（脆弱、漏配即丢失，§3/§10.1）。
 */
public interface DomainEventPublisher {

    /** 发布领域事件（类型由 producer 定义、自携带上下文，§3 framework-log） */
    void publish(Object event);
}
