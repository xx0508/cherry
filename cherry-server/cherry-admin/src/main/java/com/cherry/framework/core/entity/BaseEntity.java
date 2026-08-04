package com.cherry.framework.core.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.core.keygen.KeyGenerators;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.Instant;

/**
 * 实体基类（企业版，§5.1）。P0 阶段置于 cherry-admin；P1 下沉 framework-core。
 *
 * <p>共享表（sys_menu/sys_dict_type/sys_dict_data/sys_config/sys_api/sys_tenant）直接继承本类（无 tenant_id 列、
 * 不被 Flex TenantFactory 过滤）。审计字段由 InsertListener/UpdateListener 经 CurrentUserProvider
 * 自动填充（无上下文填 {@code SYSTEM_USER_ID}，NOT NULL 不填 null），时间一律走 listener 填 UTC
 * {@link Instant#now()}（不用 {@code @Column(onInsertValue="now()")} 走会话 time_zone，§5.1/§10.6）。
 *
 * <p>{@code id} 钉雪花（{@link KeyGenerators#snowFlakeId}）：跨租户 kick {@code WHERE user_id=?}
 * 与反向索引 {@code auth:user_tokens:{userId}} 均依赖 user_id 全局唯一（§5.1 硬不变量 Inv1）。
 * {@code create_by}/{@code update_by} 为 BIGINT NOT NULL、无 FK（审计历史完整性，§5.1）。
 */
@Data
@EqualsAndHashCode(of = "id")
public abstract class BaseEntity {

    @Id(keyType = KeyType.Generator, value = KeyGenerators.snowFlakeId)
    private Long id;

    /** 创建人 user_id（BIGINT NOT NULL，无 FK；listener 填） */
    private Long createBy;

    /** 更新人 user_id（BIGINT NOT NULL；listener 填） */
    private Long updateBy;

    /** 创建时间（UTC，listener 填 Instant.now()） */
    private Instant createTime;

    /** 更新时间（UTC，listener 填） */
    private Instant updateTime;

    /** 逻辑删除（0 未删 / 1 已删） */
    @Column(isLogicDelete = true)
    private Integer deleted = 0;

    /** 乐观锁版本（冲突返回 affected=0、不自动抛，§5.1） */
    @Column(version = true)
    private Integer version = 0;
}
