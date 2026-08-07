package com.cherry.system.domain.vo;

import com.cherry.system.domain.SysApp;
import java.time.Instant;

/**
 * sys_app 响应 VO（§8 {@code /system/app}）。<b>不含 app_secret</b>--密钥仅创建/重置时一次性回显明文
 * （{@link AppCreatedVo}），列表/详情永不返回（§3.3/§6.4）。
 */
public record SysAppVo(Long id, Long tenantId, String appName, String appKey, Integer status,
                       Integer rateQps, Long rateDay, Integer appSecretKeyVersion, Instant createTime) {

    public static SysAppVo from(SysApp a) {
        return new SysAppVo(a.getId(), a.getTenantId(), a.getAppName(), a.getAppKey(), a.getStatus(),
                a.getRateQps(), a.getRateDay(), a.getAppSecretKeyVersion(), a.getCreateTime());
    }
}
