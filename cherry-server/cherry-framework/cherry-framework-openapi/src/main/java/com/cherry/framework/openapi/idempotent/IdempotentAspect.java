package com.cherry.framework.openapi.idempotent;

import com.cherry.common.constant.CacheConstants;
import com.cherry.common.constant.OpenApiConstants;
import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 幂等切面（P5 -> framework-openapi，§10.3）。
 *
 * <p>{@code @Around("@annotation(Idempotent)")} 外层包 {@code @Transactional}（{@link Ordered#HIGHEST_PRECEDENCE}
 * 使本切面在事务代理之外）：{@code putIfAbsent} -> [txn begin -> 业务 -> commit/rollback] -> 成功保留 / 抛错 evict。
 *
 * <p><b>去重不缓存响应</b>（§4.1/§10.3）：marker 仅 check-and-set，命中即 {@link BusinessException}(409)，
 * 不返回首次结果。业务失败 evict 允许同 key 重试、成功保留拒重试。
 * <b>已知边界</b>（v1 不覆盖，§10.3）：cache marker 不与 DB txn 原子，commit-then-response-loss
 * （已提交、响应序列化失败误触发 evict）极端场景不覆盖。
 */
@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class IdempotentAspect {

    private final CacheManager cacheManager;

    public IdempotentAspect(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    @Around("@annotation(com.cherry.framework.openapi.idempotent.Idempotent)")
    public Object around(ProceedingJoinPoint pjp) throws Throwable {
        HttpServletRequest request = currentRequest();
        // 非 web 请求或无幂等键 -> 不启用幂等（放行，§10.3 默认应用于资源型 POST/PUT、查询不启用）
        if (request == null) {
            return pjp.proceed();
        }
        String key = request.getHeader(OpenApiConstants.HEADER_IDEMPOTENCY_KEY);
        if (key == null || key.isBlank()) {
            return pjp.proceed();
        }
        Cache cache = cacheManager.getCache(CacheConstants.IDEMPOTENT);
        if (cache == null) {
            // idem 缓存不可用（cache type=none 关停）-> 幂等失效，放行（prod 守卫已拒 none，§4.1）
            return pjp.proceed();
        }
        // 原子 check-and-set（§4.1/§10.3，非 check-then-set）
        Cache.ValueWrapper existing = cache.putIfAbsent(key, true);
        if (existing != null) {
            throw new BusinessException(ResultCode.DUPLICATE_SUBMISSION, "error.duplicate-submission");
        }
        try {
            return pjp.proceed();
        } catch (Throwable e) {
            // 业务失败（含 txn rollback）-> evict marker 允许重试（§10.3）
            cache.evict(key);
            throw e;
        }
    }

    /** 取当前 web 请求（无 web 上下文返 null，如异步/批处理）。 */
    private static HttpServletRequest currentRequest() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes sra) {
            return sra.getRequest();
        }
        return null;
    }
}
