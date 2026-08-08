-- ===========================================================================
-- V6: 密码策略（§6.3 安全加固）-- 密码历史表 + sys_user.password_changed_at 过期判据
-- §5.2 sys_user_password：按租户隔离、继承 BaseAuditEntity（仅 create_by/create_time + tenant_id，
--   不带 deleted/version -- 旧密码过期即物理删，软删无意义且撑大历史表）。
-- ===========================================================================

-- sys_user 增密码最后修改时间（过期判据，§6.3）。NULL 容忍：存量行回填 create_time、新行由代码置。
ALTER TABLE sys_user ADD COLUMN password_changed_at DATETIME(6) NULL COMMENT '密码最后修改时间（UTC，过期判据，§6.3）';

-- 回填存量用户：密码修改时间 = 账号创建时间（避存量用户登录即判过期；种子 admin 同此口径）
UPDATE sys_user SET password_changed_at = create_time WHERE password_changed_at IS NULL;

-- 密码历史（禁最近 N 个旧哈希重用，§5.2/§6.3）。物理删、无软删/乐观锁（BaseAuditEntity 口径）。
CREATE TABLE sys_user_password
(
    id          BIGINT       NOT NULL COMMENT '雪花 id',
    tenant_id   BIGINT       NOT NULL COMMENT '租户 id（Flex TenantFactory 自动过滤/insert 覆写，§3.3）',
    user_id     BIGINT       NOT NULL COMMENT '用户 id（全局唯一雪花，跨租户 kick 依赖，§5.1）',
    password    VARCHAR(128) NOT NULL COMMENT '旧密码 BCrypt 哈希（禁重用，§6.3）',
    create_by   BIGINT       NOT NULL COMMENT '创建人 user_id（操作者，listener 填）',
    create_time DATETIME(6)  NOT NULL COMMENT '创建时间（UTC）',
    PRIMARY KEY (id),
    KEY idx_pwd_user_tenant (tenant_id, user_id, create_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '密码历史（按租户隔离，禁最近 N 个旧哈希，§5.2/§6.3）';
