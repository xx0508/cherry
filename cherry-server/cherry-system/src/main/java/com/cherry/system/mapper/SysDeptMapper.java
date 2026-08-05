package com.cherry.system.mapper;

import com.cherry.system.domain.SysDept;
import com.mybatisflex.core.BaseMapper;

/**
 * sys_dept Mapper（§5.2）。tenant-aware（继承自 BaseTenantEntity）；部门树查询。
 */
public interface SysDeptMapper extends BaseMapper<SysDept> {
}
