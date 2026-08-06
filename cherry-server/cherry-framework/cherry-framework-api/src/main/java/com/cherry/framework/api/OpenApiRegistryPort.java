package com.cherry.framework.api;

/**
 * 开放接口注册端口（P5 -> framework-api，§3.3/§5.2/§6.4）。
 *
 * <p>供 {@code framework-openapi} 的启动扫描器（{@code @OpenApi(version/scope/category)} 注解扫描）把接口定义
 * upsert 入 {@code sys_api}（全局共享表、无 tenant_id，§5.2）。实现落 {@code cherry-system}。
 * {@code framework-openapi} 编译期只依赖本端口、不依赖 {@code cherry-system}（§3.2）。
 *
 * <p>{@code sys_api} 为共享表（{@code BaseEntity} 无 tenant_id），启动扫描（{@code ApplicationReadyEvent}）
 * 无 {@code TenantContextHolder}、{@code [NONE]} 上下文--不被哨兵 insert 拦截（共享表不经 tenant 机制，§3.3）。
 */
public interface OpenApiRegistryPort {

    /**
     * upsert 接口定义入 {@code sys_api}（{@code (path,version)} 唯一行，§5.2/§6.4）。
     *
     * @param descriptor 接口描述符（{@code @OpenApi} 扫描构造）
     */
    void upsertApi(OpenApiDescriptor descriptor);
}
