package com.cherry.system.domain;

import com.cherry.framework.core.entity.BaseTenantEntity;
import com.mybatisflex.annotation.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * sys_role_menu：角色-菜单关联（按租户隔离，§5.1）。{@code tenant_id} 冗余自 role。
 * 唯一约束 {@code (tenant_id, role_id, menu_id, deleted)} 防重复授权。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Table("sys_role_menu")
public class SysRoleMenu extends BaseTenantEntity {

    private Long roleId;

    private Long menuId;
}
