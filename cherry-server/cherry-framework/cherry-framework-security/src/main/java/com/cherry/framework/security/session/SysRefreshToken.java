package com.cherry.framework.security.session;

import com.cherry.framework.core.entity.BaseAuditEntity;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.Instant;

/**
 * sys_refresh_token：refresh token 事实源（§5.2，P2 V2__session）。继承 {@link BaseAuditEntity}
 * （仅 create_by/create_time + tenant_id，无 deleted/version，§5.1）。
 *
 * <p>{@code refresh_id} 高熵随机串（{@code @Id(keyType=NONE)}、app 生成、防枚举，§5.2）。按租户隔离。
 * 无 {@code token_version}（已全删）；refresh CAS 退化为 {@code UPDATE ... SET used=1 WHERE refresh_id=? AND used=0}
 * 行级单次使用（失配=重放/已被踢，§4.2）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Table("sys_refresh_token")
public class SysRefreshToken extends BaseAuditEntity {

    /** refresh token 串（高熵随机、仅 cookie 传递、全局唯一防枚举，§5.2/§6.3） */
    @Id(keyType = KeyType.None)
    private String refreshId;

    /** 用户 id（全局唯一；踢人 UPDATE ... WHERE user_id=? 令 stolen refresh 后续 CAS 失配，§4.2） */
    private Long userId;

    /** 单次使用标记 0/1（CAS used=0 轮换、失配即重放->全踢，§4.2） */
    private Integer used;

    /** 过期绝对时刻（UTC，refresh 7d；过期 -> 401、不触发全踢，§6.3） */
    private Instant expiresAt;
}
