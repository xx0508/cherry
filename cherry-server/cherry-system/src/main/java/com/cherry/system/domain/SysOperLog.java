package com.cherry.system.domain;

import com.cherry.framework.core.entity.BaseAuditEntity;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.mybatisflex.core.keygen.KeyGenerators;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.Instant;

/**
 * sys_oper_log：操作日志（§5.2，P4）。继承 {@link BaseAuditEntity}（create_by/create_time/tenant_id，
 * 无 deleted/version--写一次读多、按期物理清理，§5.1）。
 *
 * <p>记「操作尝试」含失败/业务事务回滚、{@code status} 区分成败（§5.2）；{@code create_by}=真实操作者
 * （{@code OperLogEventListener} 落库前设 {@code UserContextHolder}，§16）、冗余 {@code oper_name} 便于直查。
 * 按 {@link com.cherry.framework.log.OperLogEvent} 字段映射（producer 自携带上下文、listener 重建）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Table("sys_oper_log")
public class SysOperLog extends BaseAuditEntity {

    @Id(keyType = KeyType.Generator, value = KeyGenerators.snowFlakeId)
    private Long operId;

    /** 模块标题（@Log.value） */
    private String title;

    /** 业务类型（1增2删3改4导入5导出6授权7强退8生成代码9清空，§5.2） */
    private Integer businessType;

    /** 业务对象 id（可选） */
    private Long businessId;

    /** 方法名（类#方法全名） */
    private String method;

    /** 请求方式（GET/POST/PUT/DELETE） */
    private String requestMethod;

    /** 请求 URL */
    private String operUrl;

    /** 操作主机 IP */
    private String operIp;

    /** 操作地点（IP->地域，P4 留空） */
    private String operLocation;

    /** 请求参数 JSON（敏感字段脱敏） */
    private String operParam;

    /** 返回结果 JSON */
    private String jsonResult;

    /** 操作状态（0正常 1异常） */
    private Integer status;

    /** 错误消息（异常时记） */
    private String errorMsg;

    /** 耗时（毫秒） */
    private Long costTime;

    /** 操作时间（UTC，producer 填） */
    private Instant operTime;

    /** 操作人员账号（冗余 create_by 便于直查） */
    private String operName;
}
