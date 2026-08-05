package com.cherry.framework.security;

import com.cherry.common.constant.TenantConstants;
import com.cherry.framework.api.CurrentUserProvider;
import com.cherry.framework.api.TenantContextHolder;
import com.cherry.framework.api.TenantProvider;
import com.cherry.framework.api.UserContext;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.stereotype.Component;

/**
 * web 路径 TenantProvider 实现（P2 -> framework-security，接管 core 的 CherryTenantProvider）。
 *
 * <p>优先级链（§3.3）：
 * <ol>
 *   <li>{@link TenantContextHolder} 显式（runAsTenant/runCrossTenant，解析期/runAs 优先）</li>
 *   <li>{@link CurrentUserProvider}：system 作用域->[]（见全部）；超管->[]（见全部、跨租户直通，§6.2）；
 *       普通用户->[tenantId]</li>
 *   <li>无上下文、非解析期->[NONE] fail-closed（SELECT 命中零行防越权读）</li>
 * </ol>
 *
 * <p><b>超管判定（§6.2 双门槛）</b>：tenantId 命中平台租户（{@code cherry.security.platform-tenant-id}）
 * <b>且</b> roles 含超管键（{@code cherry.security.super-admin-role-key}）-> 返 []（跨租户见全量）。
 * 平台租户门槛防提权（role_key 唯一约束 per-tenant、非全局唯一，仅凭 role_key 则任意 tenant admin 可自建 admin 提权，§6.2）。
 *
 * <p>{@link ConditionalOnWebApplication}（SERVLET）--仅 web 装载；非 web 由 core 的 CherryTenantProvider 接管。
 */
@Component
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class SecurityTenantProvider implements TenantProvider {

    private final CurrentUserProvider currentUserProvider;
    private final CherrySecurityProperties properties;

    public SecurityTenantProvider(CurrentUserProvider currentUserProvider, CherrySecurityProperties properties) {
        this.currentUserProvider = currentUserProvider;
        this.properties = properties;
    }

    @Override
    public Object[] currentTenantIds() {
        // (1) 显式上下文优先：解析期 / runAs / runCrossTenant（空数组即见全部）
        Object[] explicit = TenantContextHolder.get();
        if (explicit != null) {
            return explicit;
        }

        // (2) UserContext：system 作用域见全部（[]）；超管见全部（[]，跨租户直通，§6.2）；普通用户取 tenantId
        UserContext uc = currentUserProvider.current();
        if (uc != null) {
            if (uc.system() || isSuperAdmin(uc)) {
                return new Object[0];
            }
            Long tid = uc.tenantId();
            return tid != null ? new Object[]{tid} : new Object[]{TenantConstants.NONE};
        }

        // (3) 无上下文、非解析期：fail-closed 哨兵（§3.3）
        return new Object[]{TenantConstants.NONE};
    }

    /** 超管双门槛判定（§6.2）：平台租户 + 超管键同时命中 */
    private boolean isSuperAdmin(UserContext uc) {
        Long tid = uc.tenantId();
        if (tid == null || tid != properties.getPlatformTenantId()) {
            return false;
        }
        return uc.roles() != null && uc.roles().contains(properties.getSuperAdminRoleKey());
    }
}
