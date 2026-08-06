package com.cherry.system.domain.vo;

import com.cherry.system.domain.SysLogininfor;
import java.time.Instant;

/**
 * sys_logininfor 响应 VO（§8 monitor:logininfor）。
 */
public record SysLogininforVo(
        Long infoId,
        String userName,
        String ipaddr,
        String loginLocation,
        String browser,
        String os,
        Integer status,
        String msg,
        Instant loginTime,
        Long createBy,
        Instant createTime,
        Long tenantId
) {

    public static SysLogininforVo from(SysLogininfor l) {
        return new SysLogininforVo(
                l.getInfoId(), l.getUserName(), l.getIpaddr(), l.getLoginLocation(),
                l.getBrowser(), l.getOs(), l.getStatus(), l.getMsg(), l.getLoginTime(),
                l.getCreateBy(), l.getCreateTime(), l.getTenantId());
    }
}
