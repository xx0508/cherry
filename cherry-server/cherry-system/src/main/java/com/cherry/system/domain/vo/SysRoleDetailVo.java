package com.cherry.system.domain.vo;

import java.util.List;

/**
 * sys_role 详情响应 VO（§8）：角色字段 + 已授权菜单 id 集 + 数据范围自定义部门 id 集（角色表单初始化）。
 * {@code menuIds} 经 sys_role_menu、{@code deptIds} 经 sys_role_dept（data_scope=2，§5.4）。
 */
public record SysRoleDetailVo(SysRoleVo role, List<Long> menuIds, List<Long> deptIds) {
}
