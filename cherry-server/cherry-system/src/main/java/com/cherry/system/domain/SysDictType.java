package com.cherry.system.domain;

import com.cherry.framework.core.entity.BaseEntity;
import com.mybatisflex.annotation.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * sys_dict_type：字典类型（全局共享：无 tenant_id，§5.2）。各租户共用同一字典定义。
 *
 * <p>{@code dict_type} 为字典类型码（如 {@code sys_user_sex}），被 {@link SysDictData#getDictType} 引用；
 * 唯一约束 {@code (dict_type, deleted)}（§5.1）。字典数据缓存经 {@code refreshCache} 驱逐（§4.1/§10.2）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Table("sys_dict_type")
public class SysDictType extends BaseEntity {

    /** 字典名称 */
    private String dictName;

    /** 字典类型（sys_dict_data.dict_type 引用） */
    private String dictType;

    /** 0正常 1停用 */
    private Integer status;
}
