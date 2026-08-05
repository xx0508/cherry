package com.cherry.framework.core.entity;

import com.mybatisflex.annotation.Column;
import lombok.Data;

import java.time.Instant;

/**
 * 仅审计实体基类（§5.1，与 BaseEntity 并列、非子类）。
 *
 * <p>用于会话表（sys_token/sys_refresh_token）、密码历史（sys_user_password）、日志表
 * （sys_logininfor/sys_oper_log）：写一次读多、按期物理清理不走软删、无并发更新不需乐观锁，
 * 故去 {@code deleted}/{@code version}。注意子类自定 {@code @Id}：日志表用雪花 bigint，
 * 会话表 token_id/refresh_id 为高熵随机串（非生成、防枚举，§5.2）。
 *
 * <p>审计 listener 须同时注册到 {@code BaseEntity} 与 {@code BaseAuditEntity}（§5.1：
 * registerInsertListener 按 entity 类触发、仅覆盖该类及子类，而本类与 BaseEntity 并列非子类，
 * 漏注则本类子表 create_by/create_time[NOT NULL] 不被填充 -> INSERT 撞 NOT NULL 失败）。
 */
@Data
public abstract class BaseAuditEntity {

    private Long createBy;
    private Instant createTime;

    @Column(tenantId = true)
    private Long tenantId;
}
