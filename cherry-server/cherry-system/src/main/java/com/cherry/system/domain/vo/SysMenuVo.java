package com.cherry.system.domain.vo;

import com.cherry.system.domain.SysMenu;
import java.time.Instant;

/**
 * sys_menu 响应 VO（§8）。
 */
public record SysMenuVo(Long id, Long parentId, String menuName, Integer orderNum, String path, String component,
                        String menuType, Integer visible, Integer status, String perms, String icon,
                        Integer isCache, Instant createTime) {

    public static SysMenuVo from(SysMenu m) {
        return new SysMenuVo(m.getId(), m.getParentId(), m.getMenuName(), m.getOrderNum(), m.getPath(),
                m.getComponent(), m.getMenuType(), m.getVisible(), m.getStatus(), m.getPerms(), m.getIcon(),
                m.getIsCache(), m.getCreateTime());
    }
}
