package com.cherry.system.domain.vo;

import com.cherry.system.domain.SysDept;
import java.time.Instant;

/**
 * sys_dept 响应 VO（§8）。
 */
public record SysDeptVo(Long id, Long parentId, String deptName, Integer orderNum, Integer status,
                        Long tenantId, Instant createTime) {

    public static SysDeptVo from(SysDept d) {
        return new SysDeptVo(d.getId(), d.getParentId(), d.getDeptName(), d.getOrderNum(), d.getStatus(),
                d.getTenantId(), d.getCreateTime());
    }
}
