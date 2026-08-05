package com.cherry.framework.core.tenant;

/**
 * 租户上下文缺失异常（§3.3 fail-closed 哨兵 INSERT 孤儿防护）。
 *
 * <p>tenant-aware 实体（extends {@code BaseTenantEntity}/{@code BaseAuditEntity}，含 {@code @Column(tenantId=true)}）
 * INSERT 时，Flex 经 {@code TenantFactory.getTenantIds()} 覆写 {@code tenant_id}：无租户上下文（非解析期）时
 * {@link com.cherry.framework.api.TenantProvider} 返回 {@code [NONE]}(0) -> Flex 覆写 {@code tenant_id=0} ->
 * {@link TenantGuardInsertListener} 拦截抛本异常，防孤儿脏写（tenant_id=0 的孤立行跨租户不可见、成为脏数据）。
 *
 * <p>与 SELECT 路径 fail-closed（{@code WHERE tenant_id=NONE} 命中零行防越权读，不抛错）区分：
 * INSERT 必须抛错（写入不能静默成功）。{@code runAsTenant}/{@code runCrossTenant} 显式作用域、
 * 登录用户上下文均不触发（tenant_id 非 NONE）；仅"无上下文、非解析期的裸 INSERT"命中。
 */
public class TenantContextRequiredException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public TenantContextRequiredException(String message) {
        super(message);
    }
}
