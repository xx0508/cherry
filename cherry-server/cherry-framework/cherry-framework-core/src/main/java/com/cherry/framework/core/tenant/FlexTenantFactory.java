package com.cherry.framework.core.tenant;

import com.cherry.framework.api.TenantProvider;
import com.mybatisflex.core.tenant.TenantFactory;

/**
 * MyBatis-Flex 租户工厂适配（P0 -> core）。委托 TenantProvider 取当前租户数组，Flex 据此：
 * SELECT/UPDATE/DELETE 追加 WHERE tenant_id=?/IN(...)、空数组不加条件、INSERT 经 initTenantIdIfNecessary
 * 覆写 null tenant_id（空数组保留实体显式值，§3.3）。P2 接入 SecurityTenantProvider 后超管/平台判定透明生效。
 *
 * <p>fail-closed 哨兵 INSERT 孤儿防护（§3.3）：TenantProvider 返回 [NONE] 时 Flex 会覆写 tenant_id=NONE，
 * 由 TenantGuardInsertListener（如启用）拦截抛错；P0 spike 聚焦 WHERE/INSERT 机制，哨兵插入拦截 P2 硬化。
 */
public class FlexTenantFactory implements TenantFactory {

    private final TenantProvider tenantProvider;

    public FlexTenantFactory(TenantProvider tenantProvider) {
        this.tenantProvider = tenantProvider;
    }

    @Override
    public Object[] getTenantIds() {
        return tenantProvider.currentTenantIds();
    }
}
