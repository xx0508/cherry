package com.cherry.system.domain.vo;

import com.cherry.system.domain.SysOperLog;
import java.time.Instant;

/**
 * sys_oper_log 响应 VO（§8 monitor:operlog）。
 */
public record SysOperLogVo(
        Long operId,
        String title,
        Integer businessType,
        Long businessId,
        String method,
        String requestMethod,
        String operUrl,
        String operIp,
        String operLocation,
        String operParam,
        String jsonResult,
        Integer status,
        String errorMsg,
        Long costTime,
        Instant operTime,
        String operName,
        Long createBy,
        Instant createTime,
        Long tenantId
) {

    public static SysOperLogVo from(SysOperLog l) {
        return new SysOperLogVo(
                l.getOperId(), l.getTitle(), l.getBusinessType(), l.getBusinessId(),
                l.getMethod(), l.getRequestMethod(), l.getOperUrl(), l.getOperIp(),
                l.getOperLocation(), l.getOperParam(), l.getJsonResult(), l.getStatus(),
                l.getErrorMsg(), l.getCostTime(), l.getOperTime(), l.getOperName(),
                l.getCreateBy(), l.getCreateTime(), l.getTenantId());
    }
}
