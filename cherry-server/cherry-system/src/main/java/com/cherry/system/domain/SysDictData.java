package com.cherry.system.domain;

import com.cherry.framework.core.entity.BaseEntity;
import com.mybatisflex.annotation.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * sys_dict_data：字典数据（全局共享：无 tenant_id，§5.2）。按 {@code dict_type} 关联 {@link SysDictType}。
 *
 * <p>字典数据为参考数据，按 {@code dict_type} 查询缓存（{@code @Cacheable("dict")}，§4.1/§10.2），
 * 变更经 {@code refreshCache} 驱逐（dict/config 为 local-only Caffeine、跨实例至 TTL 收敛，§4.1）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Table("sys_dict_data")
public class SysDictData extends BaseEntity {

    /** 排序 */
    private Integer dictSort;

    /** 字典标签 */
    private String dictLabel;

    /** 字典键值 */
    private String dictValue;

    /** 字典类型（关联 sys_dict_type.dict_type） */
    private String dictType;

    /** 样式属性（前端 attr） */
    private String cssClass;

    /** 表格样式（前端 list-class） */
    private String listClass;

    /** 是否默认 0否 1是 */
    private Integer isDefault;

    /** 0正常 1停用 */
    private Integer status;
}
