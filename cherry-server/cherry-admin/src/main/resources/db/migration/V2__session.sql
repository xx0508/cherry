-- ============================================================================
-- V2__session：会话表 sys_token / sys_refresh_token（§4.2，P2）。
--   · 继承 BaseAuditEntity（create_by/create_time/tenant_id；无 deleted/version——写一次读多、按期物理清理、
--     无并发更新不需乐观锁，§5.1）。token_id/refresh_id 为高熵随机串（256bit Base64url、非雪花、防枚举）。
--   · DB 事实源：validateToken miss 重建查 sys_token；refresh CAS = UPDATE ... WHERE used=0；
--     kick = runCrossTenant revoke by user_id（§4.2）。
--   · tenant_id：Flex TenantFactory insert 覆写 / SELECT 过滤；runCrossTenant 旁路（解析期 tenant 未知，§4.2）。
--   · 索引：user_id（kick 枚举 / 反向索引 auth:user_tokens:{userId}，§4.2）；refresh_id（refresh 反查 old token 撤销）；
--     expires_at（按期物理清理，§4.2）。
-- 时区口径（§10.6）：DATETIME(6) + 审计 listener 填 UTC Instant.now()。
-- 无 token_version（已全删，§4.2）；无 update_by/update_time（会话表只插入+撤销/置位、不更新主体）。
-- ============================================================================

-- ---------------------------------------------------------------------------
-- sys_token：access token 会话表（DB 事实源，§4.2）
-- ---------------------------------------------------------------------------
CREATE TABLE sys_token
(
    token_id    VARCHAR(64) NOT NULL COMMENT 'access token 串（256bit Base64url 高熵随机、防枚举，§4.2）',
    user_id     BIGINT      NOT NULL COMMENT '用户 id（全局唯一；kick WHERE user_id=? + 反向索引 auth:user_tokens:{userId}，§4.2）',
    refresh_id  VARCHAR(64) NULL COMMENT '关联 refresh_id（同发对；refresh 反查 old token 撤销，§4.2）',
    expires_at  DATETIME(6) NOT NULL COMMENT 'access 过期时间（UTC；缓存 TTL 上限 min(2h, 剩余)，§4.1）',
    revoked     INT         NOT NULL DEFAULT 0 COMMENT '撤销 0有效 1已撤销（logout/kick/refresh 旧对置 1，§4.2）',
    create_by   BIGINT      NOT NULL COMMENT '创建人 user_id（审计 listener 填，§5.1）',
    create_time DATETIME(6) NOT NULL COMMENT '创建时间（UTC）',
    tenant_id   BIGINT      NOT NULL COMMENT '租户 id（Flex insert 覆写/SELECT 过滤；runCrossTenant 旁路，§4.2）',
    PRIMARY KEY (token_id),
    KEY idx_token_user (user_id),
    KEY idx_token_refresh (refresh_id),
    KEY idx_token_expires (expires_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = 'access token 会话表（DB 事实源，§4.2）';

-- ---------------------------------------------------------------------------
-- sys_refresh_token：refresh token 会话表（refresh CAS 退化 used=0，§4.2）
--   · used=0 CAS：UPDATE ... WHERE refresh_id=? AND used=0；affected=0 即重放/已被踢 -> kickUser + 401（§4.2）
--   · 过期 -> 401、不触发全踢（自然过期非安全事件，§6.3）
-- ---------------------------------------------------------------------------
CREATE TABLE sys_refresh_token
(
    refresh_id  VARCHAR(64) NOT NULL COMMENT 'refresh token 串（256bit Base64url 高熵随机、防枚举，§4.2）',
    user_id     BIGINT      NOT NULL COMMENT '用户 id（kick markAllRefreshUsed by user_id，§4.2）',
    used        INT         NOT NULL DEFAULT 0 COMMENT '已用 0未用 1已用（refresh CAS WHERE used=0，§4.2）',
    expires_at  DATETIME(6) NOT NULL COMMENT 'refresh 过期时间（UTC；过期 -> 401 不触发全踢，§6.3）',
    create_by   BIGINT      NOT NULL COMMENT '创建人 user_id（审计 listener 填，§5.1）',
    create_time DATETIME(6) NOT NULL COMMENT '创建时间（UTC）',
    tenant_id   BIGINT      NOT NULL COMMENT '租户 id（Flex insert 覆写/SELECT 过滤，§4.2）',
    PRIMARY KEY (refresh_id),
    KEY idx_refresh_user (user_id),
    KEY idx_refresh_expires (expires_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = 'refresh token 会话表（refresh CAS 退化 used=0，§4.2）';
