package com.cherry.system.domain.vo;

/**
 * 路由元信息（§6.3）。
 *
 * @param title   菜单标题（menu_name）
 * @param icon    图标
 * @param noCache 是否禁用缓存（sys_menu.is_cache=0 否 -> noCache=true，与前端 keep-alive 语义对齐）
 */
public record MetaVo(
        String title,
        String icon,
        boolean noCache
) {
}
