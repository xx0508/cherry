-- ============================================================================
-- V1__init：cherry 系统层初始化 schema + 基础种子（§5/§13 P1）。
--   · DDL：sys_tenant + per-tenant 业务表（含 tenant_id 列）+ 全局共享表（无 tenant_id）。
--   · 种子（一次性）：默认租户 id=1、__system__ 账号 id=1（=SYSTEM_USER_ID，无密码哈希、拒发 token）、
--     admin 账号 id=2（admin123 BCrypt，tenant_id=1）。
--   · R__seed_*（可重复）：菜单树/字典/平台超管角色（tenant_id=1, role_key=admin）。
--   · 不含：会话表 sys_token/sys_refresh_token（P2 V2__session）、日志表 sys_oper_log/sys_logininfor（P4）、
--     开放接口表 sys_app/sys_api/sys_app_api（P5）。
-- 时区口径（§10.6）：DATETIME(6) + listener 填 UTC Instant.now()；种子经 Flyway 直插、显式 UTC_TIMESTAMP(6)。
-- 基类（§5.1）：共享表继承 BaseEntity（审计+deleted+version、无 tenant_id）；
--              per-tenant 业务表继承 BaseTenantEntity（+tenant_id）。
-- ============================================================================

-- ---------------------------------------------------------------------------
-- sys_tenant：租户注册表（全局共享，无 tenant_id，§5.2）
-- ---------------------------------------------------------------------------
CREATE TABLE sys_tenant
(
    id          BIGINT       NOT NULL COMMENT '租户标识（被 per-tenant 表 tenant_id 引用；非 AUTO_INCREMENT，雪花/显式置值）',
    tenant_code VARCHAR(64)  NOT NULL COMMENT '租户编码（全局唯一，登录 tenantCode 按此解析租户；解析无需 runCrossTenant，§6.3）',
    tenant_name VARCHAR(128) NOT NULL COMMENT '租户名称',
    status      INT          NOT NULL DEFAULT 0 COMMENT '状态 0正常 1停用（登录校验见 §6.3）',
    contact     VARCHAR(64)  NULL COMMENT '联系人',
    domain      VARCHAR(128) NULL COMMENT '域名（可选，subdomain 路由预留）',
    expire_time DATETIME(6)  NULL COMMENT '过期时间（可选，登录过期校验见 §6.3）',
    create_by   BIGINT       NOT NULL COMMENT '创建人 user_id（无 FK，审计历史完整性）',
    update_by   BIGINT       NOT NULL COMMENT '更新人 user_id',
    create_time DATETIME(6)  NOT NULL COMMENT '创建时间（UTC）',
    update_time DATETIME(6)  NOT NULL COMMENT '更新时间（UTC）',
    deleted     INT          NOT NULL DEFAULT 0 COMMENT '逻辑删除 0/1',
    version     INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tenant_code (tenant_code, deleted)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '租户注册表（全局共享：无 tenant_id，§5.2）';

-- ---------------------------------------------------------------------------
-- sys_user：后台用户（仅管理员，按租户隔离，§5.2）
--   id 钉雪花（KeyType.Generator、全局唯一硬不变量 Inv1）：跨租户踢人 WHERE user_id=? 与反向索引
--   auth:user_tokens:{userId} 均依赖全局唯一（§5.1）。
-- ---------------------------------------------------------------------------
CREATE TABLE sys_user
(
    id          BIGINT       NOT NULL COMMENT '用户 id（雪花，全局唯一硬不变量，§5.1）',
    tenant_id   BIGINT       NOT NULL COMMENT '租户 id（Flex TenantFactory 自动过滤/insert 覆写，§3.3）',
    dept_id     BIGINT       NULL COMMENT '部门 id（数据范围约束列，与 create_by 同维度受约束，§5.4）',
    user_name   VARCHAR(64)  NOT NULL COMMENT '登录账号（唯一约束 tenant_id+user_name+deleted，§5.1）',
    nick_name   VARCHAR(64)  NOT NULL COMMENT '昵称',
    email       VARCHAR(128) NULL COMMENT '邮箱',
    phone       VARCHAR(32)  NULL COMMENT '手机',
    sex         INT          NULL DEFAULT 0 COMMENT '性别 0男 1女 2未知',
    password    VARCHAR(128) NULL COMMENT '密码（BCrypt 哈希；__system__ 账号无哈希、TokenService.issue 拒发 token，§5.3）',
    status      INT          NOT NULL DEFAULT 0 COMMENT '状态 0正常 1停用',
    remark      VARCHAR(255) NULL COMMENT '备注',
    create_by   BIGINT       NOT NULL COMMENT '创建人 user_id',
    update_by   BIGINT       NOT NULL COMMENT '更新人 user_id',
    create_time DATETIME(6)  NOT NULL COMMENT '创建时间（UTC）',
    update_time DATETIME(6)  NOT NULL COMMENT '更新时间（UTC）',
    deleted     INT          NOT NULL DEFAULT 0 COMMENT '逻辑删除 0/1',
    version     INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_tenant_name (tenant_id, user_name, deleted),
    KEY idx_user_dept (tenant_id, dept_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '后台用户（仅管理员，按租户隔离，§5.2）';

-- ---------------------------------------------------------------------------
-- sys_dept：部门（按租户隔离，§5.2）。parent_id 驱动 data_scope=4 子树解析（§5.4）
-- ---------------------------------------------------------------------------
CREATE TABLE sys_dept
(
    id          BIGINT       NOT NULL COMMENT '部门 id（雪花）',
    tenant_id   BIGINT       NOT NULL COMMENT '租户 id',
    parent_id   BIGINT       NULL DEFAULT 0 COMMENT '父部门 id（0=根；驱动 data_scope=4 本部门及以下子树解析，§5.4）',
    dept_name   VARCHAR(64)  NOT NULL COMMENT '部门名称',
    order_num   INT          NULL DEFAULT 0 COMMENT '显示顺序',
    status      INT          NOT NULL DEFAULT 0 COMMENT '状态 0正常 1停用',
    create_by   BIGINT       NOT NULL,
    update_by   BIGINT       NOT NULL,
    create_time DATETIME(6)  NOT NULL,
    update_time DATETIME(6)  NOT NULL,
    deleted     INT          NOT NULL DEFAULT 0,
    version     INT          NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_dept_parent (tenant_id, parent_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '部门（按租户隔离，§5.2）';

-- ---------------------------------------------------------------------------
-- sys_role：角色（按租户隔离，§5.2）。role_key=admin 命中平台租户门槛即超管（§6.2）
-- ---------------------------------------------------------------------------
CREATE TABLE sys_role
(
    id                  BIGINT       NOT NULL COMMENT '角色 id（雪花）',
    tenant_id           BIGINT       NOT NULL COMMENT '租户 id',
    role_name           VARCHAR(64)  NOT NULL COMMENT '角色名称',
    role_key            VARCHAR(64)  NOT NULL COMMENT '角色键（超管键 admin 命中平台租户门槛，§6.2）',
    role_sort           INT          NOT NULL DEFAULT 0 COMMENT '显示顺序',
    data_scope          INT          NOT NULL DEFAULT 1 COMMENT '数据范围 1全部 2自定义 3本部门 4本部门及以下 5仅本人（§5.4）',
    menu_check_strictly INT          NOT NULL DEFAULT 1 COMMENT '菜单树选择项是否关联显示',
    dept_check_strictly INT          NOT NULL DEFAULT 1 COMMENT '部门树选择项是否关联显示',
    status              INT          NOT NULL DEFAULT 0 COMMENT '状态 0正常 1停用',
    create_by   BIGINT       NOT NULL,
    update_by   BIGINT       NOT NULL,
    create_time DATETIME(6)  NOT NULL,
    update_time DATETIME(6)  NOT NULL,
    deleted     INT          NOT NULL DEFAULT 0,
    version     INT          NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_role_tenant_key (tenant_id, role_key, deleted)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '角色（按租户隔离，§5.2）';

-- ---------------------------------------------------------------------------
-- sys_menu：统一资源树（全局共享：无 tenant_id，各租户共用同一菜单/权限定义，§5.2）
--   menu_type：M目录 C菜单 F按钮（§5.2）
-- ---------------------------------------------------------------------------
CREATE TABLE sys_menu
(
    id          BIGINT       NOT NULL COMMENT '菜单/资源 id（雪花）',
    parent_id   BIGINT       NULL DEFAULT 0 COMMENT '父 id（0=根）',
    menu_name   VARCHAR(64)  NOT NULL COMMENT '菜单名称',
    order_num   INT          NULL DEFAULT 0 COMMENT '显示顺序',
    path        VARCHAR(200) NULL COMMENT '路由路径',
    component   VARCHAR(255) NULL COMMENT '前端组件',
    menu_type   CHAR(1)      NOT NULL COMMENT '类型 M目录 C菜单 F按钮（§5.2）',
    visible     INT          NOT NULL DEFAULT 0 COMMENT '可见 0显示 1隐藏',
    status      INT          NOT NULL DEFAULT 0 COMMENT '状态 0正常 1停用',
    perms       VARCHAR(100) NULL COMMENT '权限标识（@PreAuthorize / @pms 用，§6.2）',
    icon        VARCHAR(100) NULL COMMENT '图标',
    is_cache    INT          NOT NULL DEFAULT 0 COMMENT '是否缓存 0否 1是',
    create_by   BIGINT       NOT NULL,
    update_by   BIGINT       NOT NULL,
    create_time DATETIME(6)  NOT NULL,
    update_time DATETIME(6)  NOT NULL,
    deleted     INT          NOT NULL DEFAULT 0,
    version     INT          NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_menu_parent (parent_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '统一资源树（全局共享：无 tenant_id，§5.2）';

-- ---------------------------------------------------------------------------
-- sys_user_role / sys_role_menu / sys_role_dept：关联（按租户隔离，tenant_id 冗余自 user/role 便于过滤 JOIN，§5.1）
--   继承 BaseTenantEntity（id + tenant_id + 审计 + deleted + version）；(tenant_id, *, deleted) 复合唯一防重复分配。
-- ---------------------------------------------------------------------------
CREATE TABLE sys_user_role
(
    id          BIGINT       NOT NULL COMMENT '雪花 id',
    tenant_id   BIGINT       NOT NULL COMMENT '租户 id（冗余自 user/role，§5.1）',
    user_id     BIGINT       NOT NULL COMMENT '用户 id',
    role_id     BIGINT       NOT NULL COMMENT '角色 id',
    create_by   BIGINT       NOT NULL,
    update_by   BIGINT       NOT NULL,
    create_time DATETIME(6)  NOT NULL,
    update_time DATETIME(6)  NOT NULL,
    deleted     INT          NOT NULL DEFAULT 0,
    version     INT          NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_role (tenant_id, user_id, role_id, deleted)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '用户-角色关联（按租户隔离，§5.1）';

CREATE TABLE sys_role_menu
(
    id          BIGINT       NOT NULL COMMENT '雪花 id',
    tenant_id   BIGINT       NOT NULL COMMENT '租户 id（冗余自 role，§5.1）',
    role_id     BIGINT       NOT NULL COMMENT '角色 id',
    menu_id     BIGINT       NOT NULL COMMENT '菜单 id',
    create_by   BIGINT       NOT NULL,
    update_by   BIGINT       NOT NULL,
    create_time DATETIME(6)  NOT NULL,
    update_time DATETIME(6)  NOT NULL,
    deleted     INT          NOT NULL DEFAULT 0,
    version     INT          NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_role_menu (tenant_id, role_id, menu_id, deleted)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '角色-菜单关联（按租户隔离，§5.1）';

CREATE TABLE sys_role_dept
(
    id          BIGINT       NOT NULL COMMENT '雪花 id',
    tenant_id   BIGINT       NOT NULL COMMENT '租户 id（冗余自 role，§5.1）',
    role_id     BIGINT       NOT NULL COMMENT '角色 id',
    dept_id     BIGINT       NOT NULL COMMENT '部门 id（data_scope=2 自定义用，§5.4）',
    create_by   BIGINT       NOT NULL,
    update_by   BIGINT       NOT NULL,
    create_time DATETIME(6)  NOT NULL,
    update_time DATETIME(6)  NOT NULL,
    deleted     INT          NOT NULL DEFAULT 0,
    version     INT          NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_role_dept (tenant_id, role_id, dept_id, deleted)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '角色-部门关联（按租户隔离，§5.1）';

-- ---------------------------------------------------------------------------
-- sys_dict_type / sys_dict_data：字典（全局共享，§5.2）
-- ---------------------------------------------------------------------------
CREATE TABLE sys_dict_type
(
    id          BIGINT       NOT NULL COMMENT '雪花 id',
    dict_name   VARCHAR(100) NOT NULL COMMENT '字典名称',
    dict_type   VARCHAR(100) NOT NULL COMMENT '字典类型（sys_dict_data.dict_type 引用）',
    status      INT          NOT NULL DEFAULT 0 COMMENT '状态 0正常 1停用',
    create_by   BIGINT       NOT NULL,
    update_by   BIGINT       NOT NULL,
    create_time DATETIME(6)  NOT NULL,
    update_time DATETIME(6)  NOT NULL,
    deleted     INT          NOT NULL DEFAULT 0,
    version     INT          NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_dict_type (dict_type, deleted)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '字典类型（全局共享，§5.2）';

CREATE TABLE sys_dict_data
(
    id          BIGINT       NOT NULL COMMENT '雪花 id',
    dict_sort   INT          NOT NULL DEFAULT 0 COMMENT '排序',
    dict_label  VARCHAR(100) NOT NULL COMMENT '字典标签',
    dict_value  VARCHAR(100) NOT NULL COMMENT '字典键值',
    dict_type   VARCHAR(100) NOT NULL COMMENT '字典类型（关联 sys_dict_type.dict_type）',
    css_class   VARCHAR(100) NULL COMMENT '样式属性',
    list_class  VARCHAR(100) NULL COMMENT '表格样式',
    is_default  INT          NOT NULL DEFAULT 0 COMMENT '是否默认 0否 1是',
    status      INT          NOT NULL DEFAULT 0 COMMENT '状态 0正常 1停用',
    create_by   BIGINT       NOT NULL,
    update_by   BIGINT       NOT NULL,
    create_time DATETIME(6)  NOT NULL,
    update_time DATETIME(6)  NOT NULL,
    deleted     INT          NOT NULL DEFAULT 0,
    version     INT          NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_dict_data_type (dict_type)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '字典数据（全局共享，§5.2）';

-- ---------------------------------------------------------------------------
-- sys_config：参数配置（全局共享，§5.2）。仅业务可调项；密钥/infra/安全开关走 env（§10.2）
-- ---------------------------------------------------------------------------
CREATE TABLE sys_config
(
    id           BIGINT       NOT NULL COMMENT '雪花 id',
    config_name  VARCHAR(100) NOT NULL COMMENT '参数名称',
    config_key   VARCHAR(100) NOT NULL COMMENT '参数键',
    config_value VARCHAR(500) NOT NULL COMMENT '参数值',
    config_type  INT          NOT NULL DEFAULT 0 COMMENT '类型 0系统内置 1业务可调（密钥/infra 走 env，§10.2）',
    create_by   BIGINT       NOT NULL,
    update_by   BIGINT       NOT NULL,
    create_time DATETIME(6)  NOT NULL,
    update_time DATETIME(6)  NOT NULL,
    deleted     INT          NOT NULL DEFAULT 0,
    version     INT          NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_config_key (config_key, deleted)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '参数配置（全局共享，§5.2）';

-- ===========================================================================
-- 一次性种子（§5.3）：
--   · 默认租户 id=1（DEFAULT_TENANT_ID，单租户部署恒为 1；可改、非 fail-closed 兜底）。
--   · __system__ 账号 id=1（=SecurityConstants.SYSTEM_USER_ID；无密码哈希、TokenService.issue 拒发 token，
--     作系统审计 create_by 来源；tenant_id=1 仅为 NOT NULL 占位，§3.3）。
--   · admin 账号 id=2（admin123 BCrypt，tenant_id=1；admin id 显式置固定值，Flyway 旁路 Flex 雪花生成器，
--     §5.3）。密码种子不得明文；prod 启动检查强改密（§12.3）。
--   create_by/update_by=1（SYSTEM_USER_ID，系统场景口径，§5.1）；时间 UTC_TIMESTAMP(6)。
--   ON DUPLICATE KEY UPDATE：dev 库复用 + baseline-on-migrate 兜底幂等（V1 经 Flyway 历史仅跑一次）。
-- ===========================================================================
INSERT INTO sys_tenant (id, tenant_code, tenant_name, status, contact, domain, expire_time,
                        create_by, update_by, create_time, update_time, deleted, version)
VALUES (1, 'default', '默认租户', 0, NULL, NULL, NULL, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0)
ON DUPLICATE KEY UPDATE tenant_name = VALUES(tenant_name), status = VALUES(status);

INSERT INTO sys_user (id, tenant_id, dept_id, user_name, nick_name, email, phone, sex, password, status, remark,
                      create_by, update_by, create_time, update_time, deleted, version)
VALUES (1, 1, NULL, '__system__', '系统账号', NULL, NULL, 0, NULL, 1, '系统审计 create_by 来源（无密码、拒发 token，§5.3）',
        1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0)
ON DUPLICATE KEY UPDATE nick_name = VALUES(nick_name), password = VALUES(password);

-- admin/admin123 BCrypt（cost=10；须完整 60 字符 `$2a$10$`+53，缺 1 即被 BCryptPasswordEncoder 判为
-- "does not look like BCrypt" 致登录 401。本地 BCrypt.hashpw 生成、checkpw("admin123") 校验通过）
INSERT INTO sys_user (id, tenant_id, dept_id, user_name, nick_name, email, phone, sex, password, status, remark,
                      create_by, update_by, create_time, update_time, deleted, version)
VALUES (2, 1, NULL, 'admin', '管理员', NULL, NULL, 0,
        '$2a$10$WCGYfg6Be7IC4m5hDJqzhe3KKrZDlvOMZ25E1GJ9H84bITlfiWimu',
        0, '平台超管（admin123，prod 启动检查强改密 §12.3）',
        1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0)
ON DUPLICATE KEY UPDATE nick_name = VALUES(nick_name), status = VALUES(status);
