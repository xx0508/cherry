package com.cherry.system.domain;

import com.cherry.framework.core.entity.BaseTenantEntity;
import com.mybatisflex.annotation.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * sys_dept：部门（按租户隔离，§5.2）。{@code parent_id} 驱动 {@code data_scope=4} 本部门及以下子树解析（§5.4）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Table("sys_dept")
public class SysDept extends BaseTenantEntity {

    /** 父部门 id（0=根） */
    private Long parentId;

    private String deptName;

    private Integer orderNum;

    /** 0正常 1停用 */
    private Integer status;
}
