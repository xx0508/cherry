package com.cherry.framework.openapi.idempotent;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 幂等键注解（P5 -> framework-openapi，§8/§10.3）。
 *
 * <p>标注于资源型 POST/PUT 方法（{@code /openapi/**} 开放接口）。{@link IdempotentAspect} 切面外层包
 * {@code @Transactional}：{@code Cache.putIfAbsent(idem:{key})} 原子 check-and-set -> 命中即拒（409 重复提交）
 * -> 未命中 proceed -> 业务抛错 rollback 后 evict marker（允许同 key 重试）、成功保留（拒重试）。
 *
 * <p>key 取 {@code Idempotency-Key} 请求头（客户端生成 UUID，§8）；无该头则不启用幂等（放行、不拒）。
 * v1 仅去重、不缓存首次响应（marker 模式，§4.1/§10.3）。多实例正确性依赖共享缓存（§4.4）。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Idempotent {
}
