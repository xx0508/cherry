package com.cherry.system.domain.vo;

import com.cherry.system.domain.SysRole;
import java.time.Instant;

/**
 * sys_role 响应 VO（列表用，§8）。
 */
public record SysRoleVo(Long id, String roleName, String roleKey, Integer roleSort, Integer dataScope,
                        Integer menuCheckStrictly, Integer deptCheckStrictly, Integer status,
                        Long tenantId, Instant createTime) {

    public static SysRoleVo from(SysRole r) {
        return new SysRoleVo(r.getId(), r.getRoleName(), r.getRoleKey(), r.getRoleSort(), r.getDataScope(),
                r.getMenuCheckStrictly(), r.getDeptCheckStrictly(), r.getStatus(), r.getTenantId(),
                r.getCreateTime());
    }
}
