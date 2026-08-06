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
 * sys_logininfor：登录日志（§5.2，P4）。继承 {@link BaseAuditEntity}（create_by/create_time/tenant_id，
 * 无 deleted/version，§5.1）。
 *
 * <p>登录/登出/refresh 鉴权事件日志。「操作者」由 {@code userName} 列承载（含失败/不存在用户名尝试、
 * 不依赖 user_id，§5.2）；{@code create_by} 取值依上下文：login/refresh permitAll 无 SecurityContext ->
 * 落 {@code SYSTEM_USER_ID}（不泄露用户存在性，§5.2），logout authenticated -> 落真实 user_id。
 * 按 {@link com.cherry.framework.log.LogininforEvent} 字段映射。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Table("sys_logininfor")
public class SysLogininfor extends BaseAuditEntity {

    @Id(keyType = KeyType.Generator, value = KeyGenerators.snowFlakeId)
    private Long infoId;

    /** 登录账号（「操作者」、含失败/不存在尝试） */
    private String userName;

    /** 登录 IP */
    private String ipaddr;

    /** 登录地点（IP->地域，P4 留空） */
    private String loginLocation;

    /** 浏览器 */
    private String browser;

    /** 操作系统 */
    private String os;

    /** 登录状态（0成功 1失败） */
    private Integer status;

    /** 提示消息 */
    private String msg;

    /** 登录时间（UTC，producer 填） */
    private Instant loginTime;
}
