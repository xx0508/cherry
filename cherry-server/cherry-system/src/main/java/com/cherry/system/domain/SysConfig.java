package com.cherry.system.domain;

import com.cherry.framework.core.entity.BaseEntity;
import com.mybatisflex.annotation.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * sys_config：参数配置（全局共享：无 tenant_id，§5.2）。仅业务可调项（站点标题/Logo、展示类阈值、非安全功能开关）；
 * 密钥/infra/安全开关走 env（§10.2 边界）。{@code config_type}=0 系统内置 / 1 业务可调。
 *
 * <p>缓存经 {@code config_key} 索引（{@code @Cacheable("config", key=...)}），变更经 {@code refreshCache} 驱逐（§4.1/§10.2）。
 * 唯一约束 {@code (config_key, deleted)}（§5.1）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Table("sys_config")
public class SysConfig extends BaseEntity {

    /** 参数名称 */
    private String configName;

    /** 参数键（唯一） */
    private String configKey;

    /** 参数值 */
    private String configValue;

    /** 类型 0系统内置 1业务可调（密钥/infra 走 env，§10.2） */
    private Integer configType;
}
