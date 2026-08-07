package com.cherry.system.domain.vo;

import java.util.List;

/**
 * 用户-角色分配对话框初始化 VO（§8 {@code GET /system/user/authRole/{userId}}）。
 *
 * <p>回显用户当前已分配角色 id 集（{@code roleIds}，含已停用角色的关联--反映真实状态、
 * 不被 {@code selectRolesByUserId} 的 status 过滤遮蔽）+ 目标租户可选角色全集（{@code roles}，
 * 供对话框渲染复选列表）。两者取自用户归属租户（超管跨租户编辑经 {@code runAsTenant} 包裹，§3.3）。
 *
 * @param roleIds 用户已分配角色 id 集（sys_user_role 真值）
 * @param roles  可选角色全集（含停用，对话框按 status 标记）
 */
public record UserAuthRoleVo(List<Long> roleIds, List<SysRoleVo> roles) {
}
