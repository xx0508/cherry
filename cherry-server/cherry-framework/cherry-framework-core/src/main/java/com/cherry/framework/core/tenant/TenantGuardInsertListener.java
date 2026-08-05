package com.cherry.framework.core.tenant;

import com.cherry.common.constant.TenantConstants;
import com.cherry.framework.core.entity.BaseAuditEntity;
import com.cherry.framework.core.entity.BaseTenantEntity;
import com.mybatisflex.annotation.InsertListener;

/**
 * 租户哨兵 INSERT 拦截（P2 硬化，§3.3）。
 *
 * <p>注册到 {@link BaseTenantEntity}.class + {@link BaseAuditEntity}.class（tenant-aware 实体）。
 * Flex 经 {@code TenantFactory.getTenantIds()} 在 INSERT 前覆写 {@code tenant_id}（tenant-init 先于
 * InsertListener，§3.3）：无上下文 -> {@code [NONE]}(0) -> 覆写 {@code tenant_id=0} -> 本 listener 拦截抛
 * {@link TenantContextRequiredException}，防孤儿脏写。共享表（extends {@code BaseEntity} 无 tenant_id 列、
 * 不注册本 listener）不受影响。
 *
 * <p>合法路径不触发：{@code runAsTenant(id)} -> {@code tenant_id=id}（非 0）；{@code runCrossTenant()} 空数组
 * -> Flex 保留实体显式值（onboarding/跨租户管理操作显式置 tenant_id）；登录用户上下文 -> {@code [tenantId]}。
 * 仅"无租户上下文、非解析期的裸 INSERT"命中（防漏推 runAsTenant/runAsSystem 的编程错误静默成脏数据）。
 */
public class TenantGuardInsertListener implements InsertListener {

    @Override
    public void onInsert(Object entity) {
        Long tenantId = null;
        if (entity instanceof BaseTenantEntity bte) {
            tenantId = bte.getTenantId();
        } else if (entity instanceof BaseAuditEntity bae) {
            tenantId = bae.getTenantId();
        } else {
            return; // 非 tenant-aware（BaseEntity 共享表），放行
        }
        if (tenantId == null || tenantId == TenantConstants.NONE) {
            throw new TenantContextRequiredException(
                    "tenant-aware 实体 INSERT 缺租户上下文（tenant_id=" + tenantId
                            + " == NONE/null）：须在 runAsTenant/runCrossTenant 作用域或登录用户上下文下执行（§3.3）");
        }
    }
}
