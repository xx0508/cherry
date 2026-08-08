package com.cherry.system.domain;

import com.cherry.framework.core.entity.BaseAuditEntity;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.mybatisflex.core.keygen.KeyGenerators;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * sys_user_password：密码历史（按租户隔离，§5.2/§6.3）。存旧密码 BCrypt 哈希，禁最近 N 个重用。
 *
 * <p>继承 {@link BaseAuditEntity}（仅 {@code create_by}/{@code create_time} + {@code tenant_id}，
 * <b>不带 {@code deleted}/{@code version}</b>--旧密码过期即物理删，软删无意义且撑大历史表，§5.2）。
 * {@code id} 钉雪花。{@code tenant_id} 经 Flex TenantFactory 自动过滤/insert 覆写（§3.3）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Table("sys_user_password")
public class SysUserPassword extends BaseAuditEntity {

    @Id(keyType = KeyType.Generator, value = KeyGenerators.snowFlakeId)
    private Long id;

    /** 用户 id（全局唯一雪花，跨租户 kick 依赖，§5.1） */
    private Long userId;

    /** 旧密码 BCrypt 哈希（禁重用，§6.3） */
    private String password;
}
