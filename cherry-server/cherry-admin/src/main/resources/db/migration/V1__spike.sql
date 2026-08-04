-- P0 tenant/dialect spike 表（P1 起由 V1__init 真实 sys_* 表替换，§13/§14）。
-- 验证：雪花 id、审计字段、tenant_id（@Column(tenantId=true)）、deleted（逻辑删）、version（乐观锁）、
--       dept_id（DataScopeDialect dept_id IN(...) × tenant_id 同 WHERE 叠加，§14）。
CREATE TABLE spike_entity
(
    id          BIGINT       NOT NULL PRIMARY KEY COMMENT '雪花 id',
    name        VARCHAR(100) NULL,
    value       VARCHAR(200) NULL,
    dept_id     BIGINT       NULL COMMENT '部门 id（dialect spike）',
    tenant_id   BIGINT       NOT NULL COMMENT '租户 id（Flex tenant）',
    create_by   BIGINT       NOT NULL COMMENT '创建人 user_id',
    update_by   BIGINT       NOT NULL COMMENT '更新人 user_id',
    create_time DATETIME(6)  NOT NULL COMMENT '创建时间（UTC）',
    update_time DATETIME(6)  NOT NULL COMMENT '更新时间（UTC）',
    deleted     INT          NOT NULL DEFAULT 0 COMMENT '逻辑删除 0/1',
    version     INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本'
) COMMENT = 'P0 tenant/dialect spike';
