package com.cherry.system.domain.vo;

import com.cherry.system.domain.SysDictType;
import java.time.Instant;

/**
 * sys_dict_type 响应 VO（§8）。
 */
public record SysDictTypeVo(Long id, String dictName, String dictType, Integer status, Instant createTime) {

    public static SysDictTypeVo from(SysDictType t) {
        return new SysDictTypeVo(t.getId(), t.getDictName(), t.getDictType(), t.getStatus(), t.getCreateTime());
    }
}
