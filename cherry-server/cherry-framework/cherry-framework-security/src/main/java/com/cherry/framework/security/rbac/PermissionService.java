package com.cherry.framework.security.rbac;

import com.cherry.framework.api.LoginUser;
import com.cherry.framework.api.UserContext;
import com.cherry.framework.security.CherrySecurityProperties;
import com.cherry.framework.security.web.LoginUserAuthentication;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * RBAC 功能权限判定服务（§6.2，SPEL 经 {@code @pms} 调用，如
 * {@code @PreAuthorize("@pms.hasPermission('system:user:delete')")}）。
 *
 * <p>权限数据源：直读 {@link SecurityContextHolder} 的 {@link LoginUser}（{@code userContext.perms/roles}），
 * **不查库**（会话内不实时刷新；改角色经「刷新用户权限」kick 强制重登，§6.3）。
 *
 * <p>**超管短路（§6.2）**：各判定前先查超管--命中平台租户（{@code tenantId == platformTenantId}）
 * **且** roles 含超管键（{@code superAdminRoleKey}）即短路返 {@code true}、**不读 perms/roles 内容**。
 * 故超管「全功能直通」不依赖被分配全部菜单、新增菜单不影响超管放行。平台租户门槛防提权：role_key 唯一约束
 * 为 per-tenant，仅凭 role_key 则任意 tenant admin 可自建 admin 角色提权（§6.2）。
 *
 * <p>bean 名 {@code pms}（SPEL {@code @pms.xxx} 按 bean 名解析）。
 */
@Component("pms")
public class PermissionService {

    private final CherrySecurityProperties properties;

    public PermissionService(CherrySecurityProperties properties) {
        this.properties = properties;
    }

    // ---------------- 功能权限 ----------------

    /** 含指定权限码（{@code @PreAuthorize("@pms.hasPermission('system:user:delete')")}） */
    public boolean hasPermission(String code) {
        LoginUser lu = currentLoginUser();
        if (lu == null) {
            return false;
        }
        if (isSuperAdmin(lu.userContext())) {
            return true;   // 超管短路（不读 perms，§6.2）
        }
        Set<String> perms = lu.userContext().perms();
        return perms != null && perms.contains(code);
    }

    /** 含任一权限码（{@code @pms.hasAnyPermission('a','b')}） */
    public boolean hasAnyPermission(String... codes) {
        LoginUser lu = currentLoginUser();
        if (lu == null) {
            return false;
        }
        if (isSuperAdmin(lu.userContext())) {
            return true;
        }
        Set<String> perms = lu.userContext().perms();
        if (perms == null || perms.isEmpty() || codes == null) {
            return false;
        }
        for (String code : codes) {
            if (perms.contains(code)) {
                return true;
            }
        }
        return false;
    }

    // ---------------- 角色 ----------------

    /** 含指定 role_key（{@code @pms.hasRole('admin')}） */
    public boolean hasRole(String roleKey) {
        LoginUser lu = currentLoginUser();
        if (lu == null) {
            return false;
        }
        if (isSuperAdmin(lu.userContext())) {
            return true;   // 超管短路
        }
        Set<String> roles = lu.userContext().roles();
        return roles != null && roles.contains(roleKey);
    }

    /** 含任一 role_key（{@code @pms.hasAnyRole('a','b')}） */
    public boolean hasAnyRole(String... roleKeys) {
        LoginUser lu = currentLoginUser();
        if (lu == null) {
            return false;
        }
        if (isSuperAdmin(lu.userContext())) {
            return true;
        }
        Set<String> roles = lu.userContext().roles();
        if (roles == null || roles.isEmpty() || roleKeys == null) {
            return false;
        }
        for (String key : roleKeys) {
            if (roles.contains(key)) {
                return true;
            }
        }
        return false;
    }

    // ---------------- helpers ----------------

    /** 超管判定（§6.2）：平台租户 + 超管键。非超管、system 作用域不短路（system 走 datascope fail-closed/审计，非全功能直通） */
    private boolean isSuperAdmin(UserContext uc) {
        if (uc == null || uc.system()) {
            return false;
        }
        Long tenantId = uc.tenantId();
        Set<String> roles = uc.roles();
        Long platformTenantId = properties.getPlatformTenantId();
        // Long 用 equals（非 == 引用比较；平台租户 id 可能 >127 越出 Long 缓存，§6.2）
        return tenantId != null
                && tenantId.equals(platformTenantId)
                && roles != null
                && roles.contains(properties.getSuperAdminRoleKey());
    }

    /** 取当前 SecurityContext 的 LoginUser（无/未认证返 null） */
    private LoginUser currentLoginUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof LoginUserAuthentication lua && auth.isAuthenticated()) {
            return lua.getLoginUser();
        }
        return null;
    }
}
