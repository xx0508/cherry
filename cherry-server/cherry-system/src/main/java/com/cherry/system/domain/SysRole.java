package com.cherry.system.domain;

import com.cherry.framework.core.entity.BaseTenantEntity;
import com.mybatisflex.annotation.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * sys_role：角色（按租户隔离，§5.2）。{@code role_key=admin} 命中平台租户门槛即超管（§6.2：
 * 超管判定须 tenantId==platformTenantId **且** role_key==superAdminRoleKey，防租户管理员同名键提权）。
 * 唯一约束 {@code (tenant_id, role_key, deleted)}（§5.1）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Table("sys_role")
public class SysRole extends BaseTenantEntity {

    private String roleName;

    /** 角色键（超管键 admin 命中平台租户门槛，§6.2） */
    private String roleKey;

    private Integer roleSort;

    /** 数据范围 1全部 2自定义 3本部门 4本部门及以下 5仅本人（§5.4） */
    private Integer dataScope;

    /** 菜单树选择项是否关联显示 */
    private Integer menuCheckStrictly;

    /** 部门树选择项是否关联显示 */
    private Integer deptCheckStrictly;

    /** 0正常 1停用 */
    private Integer status;
}
