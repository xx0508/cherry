package com.cherry.system.domain.vo;

import java.util.List;

/**
 * 前端路由 VO（§6.3 getRouters）。M 目录 / C 菜单节点构成树；F 按钮不入路由树。
 *
 * @param name      路由名
 * @param path      路由路径
 * @param component 前端组件
 * @param children  子路由
 * @param meta      路由元信息（标题/图标/缓存策略）
 */
public record RouterVo(
        String name,
        String path,
        String component,
        List<RouterVo> children,
        MetaVo meta
) {
}
