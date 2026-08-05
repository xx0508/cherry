package com.cherry.framework.security.session;

import com.cherry.framework.core.entity.BaseAuditEntity;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.Instant;

/**
 * sys_token：access token 事实源（§5.2，P2 V2__session）。继承 {@link BaseAuditEntity}
 * （仅 create_by/create_time + tenant_id，**无 deleted/version**--写一次读多、按期物理清理，§5.1）。
 *
 * <p>{@code token_id} 高熵随机不透明串（≥256bit SecureRandom base64url、即 Bearer 值与缓存/查询 key、
 * 非顺序 bigint 防枚举，§5.2），故 {@code @Id(keyType=NONE)}（app 生成、非 Flex 生成器）。
 * 按租户隔离（tenant_id，§5.2）。无 {@code token_version}（已全删，§4.2/§5.2）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Table("sys_token")
public class SysToken extends BaseAuditEntity {

    /** access token 串（高熵随机、Bearer 值、全局唯一、防枚举，§5.2） */
    @Id(keyType = KeyType.None)
    private String tokenId;

    /** 用户 id（全局唯一雪花；跨租户踢人 WHERE user_id=? 依赖全局唯一 Inv1，§5.1） */
    private Long userId;

    /** 关联 refresh_id（登出经此标 refresh used、refresh 轮换经此反查旧 tokenId，§4.2） */
    private String refreshId;

    /** 过期绝对时刻（UTC，命中 auth:token 缓存后复检 expiresAt>now，§4.1 TTL 不变量） */
    private Instant expiresAt;

    /** 撤销标记 0/1（登出/踢人/refresh 轮换置 1；空值缓存 Invalid(REVOKED)，§4.2） */
    private Integer revoked;
}
