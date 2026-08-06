-- ============================================================================
-- V4__openapi：开放接口表 sys_app / sys_api / sys_app_api（§5.2/§6.4，P5）。
--   · sys_app/sys_app_api 按**租户隔离**（继承 BaseTenantEntity、有 tenant_id）；但 sys_app.app_key **全局唯一**
--     （调用方只带 app_key、不带租户，跨租户解析见 §6.4）-> 唯一约束 (app_key, deleted) 非 per-tenant 复合。
--   · sys_api **全局共享**（继承 BaseEntity、无 tenant_id）：@OpenApi 启动扫描入库、各租户共用。
--   · (path, method, api_version) 唯一：每个 (path,version) 在 sys_api 独立行、不同 api_id，按版本粒度授权（§5.2/§6.4）。
--   · sys_api 业务版本列名 **api_version**（非 version）：避让 BaseEntity 乐观锁列 version（同名列冲突 +
--     Lombok getVersion() 返回类型不兼容致编译失败）。
--   · app_secret AES-GCM 密文存储（非哈希、HMAC 需明文重算；at-rest 可逆加密，§3.3/§6.4）；
--     app_secret_key_version 按版本选密钥（轮换/多版本共存，§10.2）。
--   · id 钉雪花（与 sys_user.id 同口径、全局唯一，避开放接口审计 create_by 混入 app_id 与 user_id 撞值，§5.1/§6.4）。
-- 时区口径（§10.6）：DATETIME(6) + 审计 listener 填 UTC Instant.now()。
-- ============================================================================

-- ---------------------------------------------------------------------------
-- sys_app：开放接口应用（按租户隔离；app_key 全局唯一例外，§5.2/§6.4）
-- ---------------------------------------------------------------------------
CREATE TABLE sys_app
(
    id                     BIGINT       NOT NULL COMMENT '应用 id（雪花、全局唯一；app 作用域 userId/审计 create_by，§6.4）',
    tenant_id              BIGINT       NOT NULL COMMENT '租户 id（Flex insert 覆写/SELECT 过滤；app_key 跨租户解析旁路，§6.4）',
    app_name               VARCHAR(128) NOT NULL COMMENT '应用名称',
    app_key                VARCHAR(128) NOT NULL COMMENT 'app_key（caller 侧凭证、全局唯一；跨租户解析，§5.1/§6.4）',
    app_secret             VARCHAR(512) NOT NULL COMMENT 'app_secret（AES-GCM 密文 base64(nonce||ct+tag)；可逆加密非哈希，§3.3/§6.4）',
    app_secret_key_version INT          NOT NULL DEFAULT 1 COMMENT '密钥版本（按版本选 AES 密钥解密，轮换/多版本，§10.2）',
    status                 INT          NOT NULL DEFAULT 0 COMMENT '状态 0 启用 1 停用',
    rate_qps               INT          NULL COMMENT 'per-app QPS 限流配额（空走默认，§6.4/§10.4）',
    rate_day               BIGINT       NULL COMMENT 'per-app 日配额（空走默认，§6.4/§10.4）',
    create_by             BIGINT       NOT NULL COMMENT '创建人（审计 listener 填，§5.1）',
    create_time           DATETIME(6)  NOT NULL COMMENT '创建时间（UTC）',
    update_by             BIGINT       NOT NULL COMMENT '更新人（审计 listener 填，§5.1）',
    update_time           DATETIME(6)  NOT NULL COMMENT '更新时间（UTC）',
    deleted               INT          NOT NULL DEFAULT 0 COMMENT '逻辑删除 0 未删 1 已删',
    version               INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    PRIMARY KEY (id),
    UNIQUE KEY uk_app_key (app_key, deleted) COMMENT 'app_key 全局唯一（跨租户、非 per-tenant 复合，§5.1/§6.4）'
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '开放接口应用（按租户隔离；app_key 全局唯一，§5.2/§6.4）';

-- ---------------------------------------------------------------------------
-- sys_api：开放接口定义（全局共享：无 tenant_id，@OpenApi 扫描入库，§5.2/§6.4）
--   业务版本列名 api_version 避让乐观锁 version（同名列冲突，见文件头）。
-- ---------------------------------------------------------------------------
CREATE TABLE sys_api
(
    id          BIGINT       NOT NULL COMMENT '接口 id（雪花；sys_app_api.api_id 外键）',
    api_name    VARCHAR(128) NOT NULL COMMENT '接口名称',
    path        VARCHAR(256) NOT NULL COMMENT 'URL 路径（不含 query）',
    method      VARCHAR(16)  NOT NULL COMMENT 'HTTP 方法（大写）',
    api_version VARCHAR(16)  NOT NULL COMMENT 'API 版本（v1/v2...；URL 版本 /v1/，§8；列名避让乐观锁 version）',
    scope       VARCHAR(128) NULL COMMENT '授权 scope（如 user.read）',
    category    VARCHAR(64)  NULL COMMENT '分类',
    status      INT          NOT NULL DEFAULT 0 COMMENT '状态 0 启用 1 停用',
    create_by   BIGINT       NOT NULL COMMENT '创建人（审计 listener 填，§5.1）',
    create_time DATETIME(6)  NOT NULL COMMENT '创建时间（UTC）',
    update_by   BIGINT       NOT NULL COMMENT '更新人（审计 listener 填，§5.1）',
    update_time DATETIME(6)  NOT NULL COMMENT '更新时间（UTC）',
    deleted     INT          NOT NULL DEFAULT 0 COMMENT '逻辑删除 0 未删 1 已删',
    version     INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    PRIMARY KEY (id),
    UNIQUE KEY uk_api_path_method_apiversion (path, method, api_version, deleted) COMMENT '接口唯一：(path,method,api_version)，§5.2/§6.4'
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '开放接口定义（全局共享、无 tenant_id，@OpenApi 扫描入库，§5.2/§6.4）';

-- ---------------------------------------------------------------------------
-- sys_app_api：开放接口授权矩阵（按租户隔离；app × api 多对多授权，§5.2/§6.4）
--   · 无 version 列：版本经 api_id 区分（每个 (path,version) 不同 api_id，§5.2/§6.4）
--   · OpenApiAuthPort.isAuthorized(appId,path,method,version) -> 定位 api_id -> 命中本表即授权
-- ---------------------------------------------------------------------------
CREATE TABLE sys_app_api
(
    id          BIGINT      NOT NULL COMMENT '主键（雪花）',
    tenant_id   BIGINT      NOT NULL COMMENT '租户 id（Flex insert 覆写/SELECT 过滤；按 app 租户授权矩阵，§6.4）',
    app_id      BIGINT      NOT NULL COMMENT 'app_id（sys_app.id）',
    api_id      BIGINT      NOT NULL COMMENT 'api_id（sys_api.id）',
    create_by   BIGINT      NOT NULL COMMENT '创建人（审计 listener 填，§5.1）',
    create_time DATETIME(6) NOT NULL COMMENT '创建时间（UTC）',
    update_by   BIGINT      NOT NULL COMMENT '更新人（审计 listener 填，§5.1）',
    update_time DATETIME(6) NOT NULL COMMENT '更新时间（UTC）',
    deleted     INT         NOT NULL DEFAULT 0 COMMENT '逻辑删除 0 未删 1 已删',
    version     INT         NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    PRIMARY KEY (id),
    UNIQUE KEY uk_app_api (tenant_id, app_id, api_id, deleted) COMMENT '授权矩阵唯一（per-tenant，§5.2）',
    KEY idx_app_api_app (app_id),
    KEY idx_app_api_api (api_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '开放接口授权矩阵（按租户隔离，app × api，§5.2/§6.4）';
