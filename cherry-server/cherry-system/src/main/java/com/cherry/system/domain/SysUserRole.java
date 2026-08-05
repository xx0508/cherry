package com.cherry.system.domain;

import com.cherry.framework.core.entity.BaseTenantEntity;
import com.mybatisflex.annotation.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * sys_user_role：用户-角色关联（按租户隔离，§5.1）。{@code tenant_id} 冗余自 user/role 便于过滤 JOIN。
 * 唯一约束 {@code (tenant_id, user_id, role_id, deleted)} 防重复分配。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Table("sys_user_role")
public class SysUserRole extends BaseTenantEntity {

    private Long userId;

    private Long roleId;
}
