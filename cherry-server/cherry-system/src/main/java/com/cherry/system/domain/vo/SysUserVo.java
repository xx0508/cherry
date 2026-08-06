package com.cherry.system.domain.vo;

import com.cherry.system.domain.SysUser;
import java.time.Instant;

/**
 * sys_user 响应 VO（§8）。**不暴露 password**（BCrypt 哈希不回前端，§6 安全加固）。
 */
public record SysUserVo(Long id, Long deptId, String userName, String nickName, String email, String phone,
                        Integer sex, Integer status, String remark, Long tenantId, Instant createTime) {

    public static SysUserVo from(SysUser u) {
        return new SysUserVo(u.getId(), u.getDeptId(), u.getUserName(), u.getNickName(), u.getEmail(),
                u.getPhone(), u.getSex(), u.getStatus(), u.getRemark(), u.getTenantId(), u.getCreateTime());
    }
}
