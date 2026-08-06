package com.cherry.framework.log;

import java.time.Instant;

/**
 * 操作日志事件（§3 framework-log，P4）。由 {@link OperLogAspect} 在请求线程发布、**自携带上下文**
 * （{@code tenantId/userId/username/deptId}，§3 framework-log / §16），cherry-system listener 异步落库前据此
 * 重建 {@code TenantContextHolder}+{@code UserContextHolder}（不依赖 @Async 隐式传播、脆弱漏配即丢失，§3）。
 *
 * <p>字段映射 {@code sys_oper_log}（§5.2）：{@code oper_id}（listener 落库时雪花生成、不在事件）、
 * {@code title}/{@code business_type}/{@code business_id}/{@code method}/{@code request_method}/{@code oper_url}/
 * {@code oper_ip}/{@code oper_location}/{@code oper_param}/{@code json_result}/{@code status}/{@code error_msg}/
 * {@code cost_time}/{@code oper_time}；{@code create_by}=真实操作者（listener 设 UserContextHolder）、
 * 冗余 {@code oper_name} 便于直查。
 *
 * <p>记「操作尝试」含失败/业务事务回滚、{@code status} 区分成败（0 正常 / 1 异常，§5.2）。
 */
public record OperLogEvent(
        Long tenantId,
        Long userId,
        String username,
        Long deptId,
        String operName,
        String title,
        int businessType,
        Long businessId,
        String method,
        String requestMethod,
        String operUrl,
        String operIp,
        String operLocation,
        String operParam,
        String jsonResult,
        int status,
        String errorMsg,
        long costTime,
        Instant operTime
) {
}
