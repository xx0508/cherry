package com.cherry.system.service;

import com.cherry.framework.api.LoginUserLoadPort;
import com.cherry.framework.api.TenantContextHolder;
import com.cherry.framework.api.UserContext;
import com.cherry.framework.security.CherrySecurityProperties;
import com.cherry.system.domain.SysRole;
import com.cherry.system.domain.SysRoleDept;
import com.cherry.system.domain.SysUser;
import com.cherry.system.mapper.SysRoleDeptMapper;
import com.cherry.system.mapper.SysUserMapper;
import com.mybatisflex.core.query.QueryWrapper;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static com.cherry.system.domain.table.SysRoleDeptTableDef.SYS_ROLE_DEPT;
import static com.cherry.system.domain.table.SysUserTableDef.SYS_USER;

/**
 * 用户服务（§5.2/§6.3）。实现 {@link LoginUserLoadPort}（TokenService miss 重建/refresh 降级回桥）+
 * 登录候选加载 {@link #loadForLogin} + {@link #buildUserContext}。
 *
 * <p>tenant 上下文（§3.3）：
 * <ul>
 *   <li>{@link #loadByUserId}：caller（TokenService）已 {@code runAsTenant(tenantId)}，本方法仅按 userId 取 +
 *       构造 UserContext（roles/perms/dataScope/deptIdSet 按该租户隔离 join，§3.3）。</li>
 *   <li>{@link #loadForLogin}：登录期无 tenant 上下文，内部 {@code runAsTenant(tenantId)} 自闭环。</li>
 *   <li>{@link #buildUserContext}：caller 须 {@code runAsTenant(tenantId)}（登录由 AuthController 包裹，
 *       miss 重建由 TokenService 已包裹）。</li>
 * </ul>
 * 停用（status=1）/软删（Flex isLogicDelete 自动过滤 deleted=0）-> {@code loadByUserId} 返 null
 * -> validateToken 映射 {@code Invalid(USER_DISABLED)}（§3.3）。
 */
@Service
public class SysUserService implements LoginUserLoadPort {

    private final SysUserMapper userMapper;
    private final SysRoleService roleService;
    private final SysMenuService menuService;
    private final SysRoleDeptMapper roleDeptMapper;
    private final CherrySecurityProperties properties;

    public SysUserService(SysUserMapper userMapper, SysRoleService roleService, SysMenuService menuService,
                          SysRoleDeptMapper roleDeptMapper, CherrySecurityProperties properties) {
        this.userMapper = userMapper;
        this.roleService = roleService;
        this.menuService = menuService;
        this.roleDeptMapper = roleDeptMapper;
        this.properties = properties;
    }

    // ---------------- LoginUserLoadPort ----------------

    @Override
    public UserContext loadByUserId(Long userId) {
        // caller（TokenService）已 runAsTenant；Flex 自动过滤 tenant_id + isLogicDelete
        SysUser user = userMapper.selectOneById(userId);
        if (user == null || (user.getStatus() != null && user.getStatus() == 1)) {
            return null;   // 停用/软删 -> null（§3.3）
        }
        return buildUserContext(user);
    }

    // ---------------- 登录 ----------------

    /**
     * 登录候选加载（§6.3）。tenant 内按 username 取；停用 / {@code __system__} 无密码 / 未找到 -> 返 null
     * （等时化由 AuthController dummy BCrypt 兜底，§6.3）。内部 {@code runAsTenant} 自闭环。
     */
    public SysUser loadForLogin(Long tenantId, String username) {
        if (tenantId == null || username == null || username.isBlank()) {
            return null;
        }
        return TenantContextHolder.runAsTenant(tenantId, () -> {
            SysUser user = userMapper.selectOneByQuery(
                    QueryWrapper.create().where(SYS_USER.USER_NAME.eq(username)));
            if (user == null) {
                return null;
            }
            if (user.getStatus() != null && user.getStatus() == 1) {
                return null;   // 停用拒登（与“停用即踢”互补：踢清存量、拒登挡新增，§6.3）
            }
            if (user.getPassword() == null || user.getPassword().isBlank()) {
                return null;   // __system__ 无密码哈希、拒登（§5.3）
            }
            return user;
        });
    }

    /**
     * 构造 {@link UserContext}（roles/perms/dataScope/deptIdSet；caller 须 runAsTenant，§6.3）。
     *
     * <ul>
     *   <li>roles：经 sys_user_role 取 role_key 集（供超管判定）。</li>
     *   <li>perms：经 sys_user_role -> sys_role_menu -> sys_menu 取权限码 union（§6.2）。</li>
     *   <li>dataScope：超管=ALL；否则多角色取最宽（min data_scope，1=全部最宽，§6.2）。</li>
     *   <li>deptIdSet：data_scope=2 自定义部门集（sys_role_dept，§5.4）。</li>
     * </ul>
     */
    public UserContext buildUserContext(SysUser user) {
        Long userId = user.getId();
        Long tenantId = user.getTenantId();

        List<SysRole> roles = roleService.selectRolesByUserId(userId);
        Set<String> roleKeys = roles.stream()
                .map(SysRole::getRoleKey)
                .filter(k -> k != null && !k.isBlank())
                .collect(Collectors.toSet());
        Set<String> perms = menuService.selectPermsByUserId(userId);

        boolean superAdmin = isSuperAdmin(tenantId, roleKeys);

        int dataScope;
        Set<Long> deptIdSet;
        if (superAdmin) {
            dataScope = UserContext.DATA_SCOPE_ALL;
            deptIdSet = Set.of();
        } else if (roles.isEmpty()) {
            dataScope = UserContext.DATA_SCOPE_ALL;   // 无角色默认全部（P3 占位、P4 精化）
            deptIdSet = Set.of();
        } else {
            dataScope = roles.stream()
                    .map(SysRole::getDataScope)
                    .filter(Objects::nonNull)
                    .mapToInt(Integer::intValue)
                    .min().orElse(UserContext.DATA_SCOPE_ALL);
            deptIdSet = collectDeptIds(roles);
        }
        return new UserContext(userId, tenantId, user.getUserName(), user.getDeptId(),
                deptIdSet, dataScope, roleKeys, perms, false);
    }

    // ---------------- internals ----------------

    /** 超管双门槛判定（§6.2）：平台租户 + 超管键同时命中。 */
    private boolean isSuperAdmin(Long tenantId, Set<String> roleKeys) {
        if (tenantId == null || !tenantId.equals(properties.getPlatformTenantId())) {
            return false;
        }
        return roleKeys != null && roleKeys.contains(properties.getSuperAdminRoleKey());
    }

    /** data_scope=2 自定义部门集（跨用户所有 data_scope=2 角色的 sys_role_dept，§5.4） */
    private Set<Long> collectDeptIds(List<SysRole> roles) {
        Set<Long> customRoleIds = roles.stream()
                .filter(r -> r.getDataScope() != null && r.getDataScope() == 2)
                .map(SysRole::getId)
                .collect(Collectors.toSet());
        if (customRoleIds.isEmpty()) {
            return Set.of();
        }
        return roleDeptMapper.selectListByQuery(
                        QueryWrapper.create().where(SYS_ROLE_DEPT.ROLE_ID.in(customRoleIds)))
                .stream()
                .map(SysRoleDept::getDeptId)
                .collect(Collectors.toSet());
    }
}
