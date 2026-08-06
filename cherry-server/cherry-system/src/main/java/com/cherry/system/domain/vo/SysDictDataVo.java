package com.cherry.system.domain.vo;

import com.cherry.system.domain.SysDictData;
import java.time.Instant;

/**
 * sys_dict_data 响应 VO（§8）。
 */
public record SysDictDataVo(Long id, Integer dictSort, String dictLabel, String dictValue, String dictType,
                            String cssClass, String listClass, Integer isDefault, Integer status, Instant createTime) {

    public static SysDictDataVo from(SysDictData d) {
        return new SysDictDataVo(d.getId(), d.getDictSort(), d.getDictLabel(), d.getDictValue(), d.getDictType(),
                d.getCssClass(), d.getListClass(), d.getIsDefault(), d.getStatus(), d.getCreateTime());
    }
}
