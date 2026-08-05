package com.cherry.system.service;

import com.cherry.system.domain.SysRole;
import com.cherry.system.domain.SysUserRole;
import com.cherry.system.mapper.SysRoleMapper;
import com.cherry.system.mapper.SysUserRoleMapper;
import com.mybatisflex.core.query.QueryWrapper;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static com.cherry.system.domain.table.SysUserRoleTableDef.SYS_USER_ROLE;

/**
 * 角色服务（§5.4/§6.2）。角色按租户隔离（{@code sys_role/sys_user_role}），caller 须在 tenant 上下文内
 * （登录经 {@code runAsTenant}、请求期经 {@code SecurityTenantProvider} 回退 LoginUser.tenantId，§3.3）。
 */
@Service
public class SysRoleService {

    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;

    public SysRoleService(SysRoleMapper roleMapper, SysUserRoleMapper userRoleMapper) {
        this.roleMapper = roleMapper;
        this.userRoleMapper = userRoleMapper;
    }

    /**
     * 查用户启用的角色（经 sys_user_role 关联，Flex 自动过滤 tenant_id，§5.4）。
     * 过滤 status=1（停用角色不授予权限/数据范围）。
     */
    public List<SysRole> selectRolesByUserId(Long userId) {
        if (userId == null) {
            return Collections.emptyList();
        }
        List<SysUserRole> userRoles = userRoleMapper.selectListByQuery(
                QueryWrapper.create().where(SYS_USER_ROLE.USER_ID.eq(userId)));
        if (userRoles.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Long> roleIds = userRoles.stream()
                .map(SysUserRole::getRoleId)
                .collect(Collectors.toSet());
        return roleMapper.selectListByIds(roleIds).stream()
                .filter(r -> r.getStatus() == null || r.getStatus() == 0)
                .toList();
    }

    /** 用户角色 role_key 集（供超管判定/UserContext.roles，§6.2）。 */
    public Set<String> selectRoleKeysByUserId(Long userId) {
        return selectRolesByUserId(userId).stream()
                .map(SysRole::getRoleKey)
                .filter(k -> k != null && !k.isBlank())
                .collect(Collectors.toSet());
    }
}
