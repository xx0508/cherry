package com.cherry.system.domain;

import com.cherry.framework.core.entity.BaseTenantEntity;
import com.mybatisflex.annotation.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.Instant;

/**
 * sys_user：后台用户（仅管理员，按租户隔离，§5.2）。{@code id} 钉雪花（全局唯一硬不变量 Inv1，
 * 跨租户踢人 {@code WHERE user_id=?} 与反向索引 {@code auth:user_tokens:{userId}} 均依赖，§5.1）。
 *
 * <p>{@code password} BCrypt 哈希；{@code __system__} 账号无哈希、{@code TokenService.issue} 拒发 token（§5.3）。
 * 唯一约束 {@code (tenant_id, user_name, deleted)}（§5.1）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Table("sys_user")
public class SysUser extends BaseTenantEntity {

    /** 部门 id（数据范围约束列，§5.4） */
    private Long deptId;

    private String userName;

    private String nickName;

    private String email;

    private String phone;

    /** 性别 0男 1女 2未知 */
    private Integer sex;

    /** BCrypt 哈希；__system__ 账号 null */
    private String password;

    /** 密码最后修改时间（UTC，过期判据，§6.3；V6 回填存量= create_time） */
    private Instant passwordChangedAt;

    /** 0正常 1停用 */
    private Integer status;

    private String remark;
}
