package com.cherry.framework.core.tenant;

import com.cherry.framework.api.CurrentUserProvider;
import com.cherry.framework.api.TenantContextHolder;
import com.cherry.framework.api.TenantProvider;
import com.cherry.framework.api.UserContext;
import com.cherry.common.constant.TenantConstants;
import org.springframework.stereotype.Component;

/**
 * 租户上下文提供者（P0 -> core；P2 -> framework-security.SecurityTenantProvider 接管超管/平台判定）。
 *
 * <p>优先级链（§3.3）：
 * <ol>
 *   <li>TenantContextHolder 显式（runAsTenant/runCrossTenant，解析期优先）</li>
 *   <li>CurrentUserProvider：system 作用域→[]（见全部）；普通用户→[tenantId]</li>
 *   <li>无上下文、非解析期→[NONE] fail-closed（SELECT 命中零行防越权读）</li>
 * </ol>
 * P0 未接超管平台判定（[NONE]/[] 二分足够 tenant spike），P2 SecurityTenantProvider 补全。
 */
@Component
public class CherryTenantProvider implements TenantProvider {

    private final CurrentUserProvider currentUserProvider;

    public CherryTenantProvider(CurrentUserProvider currentUserProvider) {
        this.currentUserProvider = currentUserProvider;
    }

    @Override
    public Object[] currentTenantIds() {
        // (1) 显式上下文优先：解析期 / runAs / runCrossTenant（空数组即见全部）
        Object[] explicit = TenantContextHolder.get();
        if (explicit != null) {
            return explicit;
        }

        // (2) UserContext：system 作用域见全部（[]）；普通用户取其 tenantId
        UserContext uc = currentUserProvider.current();
        if (uc != null) {
            if (uc.system()) {
                return new Object[0];
            }
            Long tid = uc.tenantId();
            return tid != null ? new Object[]{tid} : new Object[]{TenantConstants.NONE};
        }

        // (3) 无上下文、非解析期：fail-closed 哨兵（§3.3）
        return new Object[]{TenantConstants.NONE};
    }
}
