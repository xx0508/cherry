package com.cherry.framework.web;

import com.cherry.framework.api.DomainEventPublisher;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * {@link DomainEventPublisher} 的 Spring 适配（P1 -> framework-web，§3.1）。
 *
 * <p>委托 Spring {@link ApplicationEventPublisher} 发布；listener 端（cherry-system oper_log 等，P4）
 * 用 {@code @EventListener} 接收。把"领域事件"语义与 Spring 事件 API 解耦：跨切面模块只依赖
 * framework-api 端口、不直接耦合 Spring 事件类型（DIP，§3.1）。
 */
@Component
public class SpringDomainEventPublisher implements DomainEventPublisher {

    private final ApplicationEventPublisher applicationEventPublisher;

    public SpringDomainEventPublisher(ApplicationEventPublisher applicationEventPublisher) {
        this.applicationEventPublisher = applicationEventPublisher;
    }

    @Override
    public void publish(Object event) {
        applicationEventPublisher.publishEvent(event);
    }
}
