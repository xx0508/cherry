package com.cherry.system.mapper;

import com.cherry.system.domain.SysMenu;
import com.mybatisflex.core.BaseMapper;

/**
 * sys_menu Mapper（§5.2）。全局共享（继承 BaseEntity、无 tenant_id）；菜单树/权限标识查询。
 */
public interface SysMenuMapper extends BaseMapper<SysMenu> {
}
