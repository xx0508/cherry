package com.cherry.system.domain.vo;

import java.util.Set;

/**
 * 当前用户信息 VO（§6.3 /auth/userInfo）。前端登录后拉取，携带角色键/权限码供菜单与按钮级鉴权。
 *
 * @param userId   用户 id
 * @param username 登录账号
 * @param tenantId 租户 id
 * @param roles    角色 role_key 集（供超管判定/前端标签）
 * @param perms    权限码集（@pms 比对口径，登录一次性载入，§6.3）
 */
public record UserInfoVo(
        Long userId,
        String username,
        Long tenantId,
        Set<String> roles,
        Set<String> perms
) {
}
