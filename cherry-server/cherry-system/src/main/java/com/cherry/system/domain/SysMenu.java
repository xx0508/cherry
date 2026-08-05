package com.cherry.system.domain;

import com.cherry.framework.core.entity.BaseEntity;
import com.mybatisflex.annotation.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * sys_menu：统一资源树（全局共享：无 tenant_id，各租户共用同一菜单/权限定义，§5.2）。
 * {@code menu_type}：M目录 C菜单 F按钮；{@code perms} 权限标识供 {@code @PreAuthorize("@pms.hasPermission(...)")} 判定（§6.2）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Table("sys_menu")
public class SysMenu extends BaseEntity {

    /** 父 id（0=根） */
    private Long parentId;

    private String menuName;

    private Integer orderNum;

    /** 路由路径 */
    private String path;

    /** 前端组件 */
    private String component;

    /** 类型 M目录 C菜单 F按钮 */
    private String menuType;

    /** 可见 0显示 1隐藏 */
    private Integer visible;

    /** 0正常 1停用 */
    private Integer status;

    /** 权限标识（@pms 用，§6.2） */
    private String perms;

    private String icon;

    /** 是否缓存 0否 1是 */
    private Integer isCache;
}
