package com.cherry.system.domain;

import com.cherry.framework.core.entity.BaseTenantEntity;
import com.mybatisflex.annotation.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * sys_role_dept：角色-部门关联（按租户隔离，§5.1）。{@code data_scope=2} 自定义部门集用（§5.4）。
 * 唯一约束 {@code (tenant_id, role_id, dept_id, deleted)} 防重复分配。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Table("sys_role_dept")
public class SysRoleDept extends BaseTenantEntity {

    private Long roleId;

    private Long deptId;
}
