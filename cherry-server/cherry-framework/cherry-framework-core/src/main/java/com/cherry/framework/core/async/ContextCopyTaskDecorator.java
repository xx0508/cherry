package com.cherry.framework.core.async;

import com.cherry.framework.api.TenantContextHolder;
import com.cherry.framework.api.UserContextHolder;
import com.cherry.framework.api.UserContext;
import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;

import java.util.Map;

/**
 * 异步上下文拷贝装饰器（§3.3/§11）。{@code @Async} / 虚拟线程执行器每任务包装：
 * 从提交线程捕获 MDC（traceId/spanId）+ UserContextHolder + TenantContextHolder，
 * 在子线程（含虚拟线程）应用、finally 恢复原值清理防泄漏。
 *
 * <p>Boot 检测到 {@link TaskDecorator} bean 自动注入 applicationTaskExecutor 与 mvc async executor。
 */
public class ContextCopyTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(Runnable runnable) {
        Map<String, String> mdc = MDC.getCopyOfContextMap();
        UserContext userCtx = UserContextHolder.snapshot();
        Object[] tenantCtx = TenantContextHolder.snapshot();
        return () -> {
            Map<String, String> prevMdc = MDC.getCopyOfContextMap();
            if (mdc != null) {
                MDC.setContextMap(mdc);
            } else {
                MDC.clear();
            }
            UserContext prevUser = UserContextHolder.snapshot();
            UserContextHolder.apply(userCtx);
            Object[] prevTenant = TenantContextHolder.snapshot();
            TenantContextHolder.apply(tenantCtx);
            try {
                runnable.run();
            } finally {
                if (prevMdc != null) {
                    MDC.setContextMap(prevMdc);
                } else {
                    MDC.clear();
                }
                UserContextHolder.apply(prevUser);
                TenantContextHolder.apply(prevTenant);
            }
        };
    }
}
