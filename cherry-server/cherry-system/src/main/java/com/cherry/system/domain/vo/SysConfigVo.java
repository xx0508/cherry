package com.cherry.system.domain.vo;

import com.cherry.system.domain.SysConfig;
import java.time.Instant;

/**
 * sys_config 响应 VO（§8）。
 */
public record SysConfigVo(Long id, String configName, String configKey, String configValue, Integer configType,
                          Instant createTime) {

    public static SysConfigVo from(SysConfig c) {
        return new SysConfigVo(c.getId(), c.getConfigName(), c.getConfigKey(), c.getConfigValue(),
                c.getConfigType(), c.getCreateTime());
    }
}
