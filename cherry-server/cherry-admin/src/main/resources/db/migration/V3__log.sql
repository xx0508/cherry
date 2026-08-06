-- ============================================================================
-- V3__log：日志表 sys_oper_log / sys_logininfor（§5.2，P4）。
--   · 继承 BaseAuditEntity（create_by/create_time/tenant_id；无 deleted/version--写一次读多、按期物理清理、
--     无并发更新不需乐观锁，§5.1）。oper_id/info_id 雪花 bigint（@Id KeyType.Generator snowFlakeId）。
--   · sys_oper_log：记「操作尝试」含失败/业务事务回滚、status 区分成败（§5.2）；create_by=真实操作者
--     （OperLogEventListener 落库前设 UserContextHolder，§16）、冗余 oper_name 便于直查。
--   · sys_logininfor：登录/登出/refresh 鉴权事件；「操作者」由 user_name 列承载（含失败/不存在用户名尝试，
--     §5.2）；login/refresh permitAll 无 SecurityContext -> create_by 落 SYSTEM_USER_ID（§5.1、不泄露用户存在性）。
--   · tenant_id：Flex TenantFactory insert 覆写 / SELECT 过滤；listener 经 runAsTenant(event.tenantId) 重建（§16）。
--   · 索引（§5.3）：sys_oper_log.create_time、sys_logininfor.login_time 高频查询、tenant_id 租户过滤。
-- 时区口径（§10.6）：DATETIME(6) + 审计 listener 填 UTC Instant.now()（oper_time/login_time 由 producer 填）。
-- 合规边界（§1）：sys_oper_log 为可查可删日志（/monitor/operlog 支持 clean），非 append-only/WORM 审计链。
-- ============================================================================

-- ---------------------------------------------------------------------------
-- sys_oper_log：操作日志（§5.2）
-- ---------------------------------------------------------------------------
CREATE TABLE sys_oper_log
(
    oper_id        BIGINT       NOT NULL COMMENT '日志主键（雪花，§5.2）',
    title          VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '模块标题（@Log.value，§5.2）',
    business_type  INT          NOT NULL DEFAULT 0 COMMENT '业务类型（1增2删3改4导入5导出6授权7强退8生成代码9清空，§5.2）',
    business_id    BIGINT       NULL COMMENT '业务对象 id（可选，§5.2）',
    method         VARCHAR(200) NOT NULL DEFAULT '' COMMENT '方法名（类#方法全名，§5.2）',
    request_method VARCHAR(10)  NULL COMMENT '请求方式（GET/POST/PUT/DELETE，§5.2）',
    oper_url       VARCHAR(255) NULL COMMENT '请求 URL（§5.2）',
    oper_ip        VARCHAR(128) NULL COMMENT '操作主机 IP（X-Forwarded-For 链首/X-Real-IP/remoteAddr，§5.2）',
    oper_location  VARCHAR(255) NULL COMMENT '操作地点（IP->地域，P4 留空，§5.2）',
    oper_param     LONGTEXT     NULL COMMENT '请求参数 JSON（敏感字段脱敏，§5.2/§6.3）',
    json_result    LONGTEXT     NULL COMMENT '返回结果 JSON（成功时记，§5.2）',
    status         INT          NOT NULL DEFAULT 0 COMMENT '操作状态（0正常 1异常，§5.2）',
    error_msg      VARCHAR(2000) NULL COMMENT '错误消息（异常时记，§5.2）',
    cost_time      BIGINT       NOT NULL DEFAULT 0 COMMENT '耗时（毫秒，§5.2）',
    oper_time      DATETIME(6)  NULL COMMENT '操作时间（UTC，producer 填，§5.2）',
    oper_name      VARCHAR(64)  NULL COMMENT '操作人员账号（冗余 create_by 便于直查，§5.2）',
    create_by      BIGINT       NOT NULL COMMENT '操作者 user_id（审计 listener 填、=真实操作者，§5.1/§16）',
    create_time    DATETIME(6)  NOT NULL COMMENT '创建时间（UTC，listener 填）',
    tenant_id      BIGINT       NOT NULL COMMENT '租户 id（Flex insert 覆写/SELECT 过滤，§5.2）',
    PRIMARY KEY (oper_id),
    KEY idx_operlog_tenant (tenant_id),
    KEY idx_operlog_create_time (create_time),
    KEY idx_operlog_business_type (business_type)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '操作日志表（§5.2，按租户隔离、按期物理清理）';

-- ---------------------------------------------------------------------------
-- sys_logininfor：登录日志（§5.2）
-- ---------------------------------------------------------------------------
CREATE TABLE sys_logininfor
(
    info_id        BIGINT       NOT NULL COMMENT '日志主键（雪花，§5.2）',
    user_name      VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '登录账号（「操作者」、含失败/不存在尝试，§5.2）',
    ipaddr         VARCHAR(128) NULL COMMENT '登录 IP（§5.2）',
    login_location VARCHAR(255) NULL COMMENT '登录地点（IP->地域，P4 留空，§5.2）',
    browser        VARCHAR(128) NULL COMMENT '浏览器（User-Agent 解析，§5.2）',
    os             VARCHAR(128) NULL COMMENT '操作系统（User-Agent 解析，§5.2）',
    status         INT          NOT NULL DEFAULT 0 COMMENT '登录状态（0成功 1失败，§5.2）',
    msg            VARCHAR(255) NULL COMMENT '提示消息（§5.2）',
    login_time     DATETIME(6)  NULL COMMENT '登录时间（UTC，producer 填，§5.2）',
    create_by      BIGINT       NOT NULL COMMENT '操作者 user_id（login/refresh 落 SYSTEM_USER_ID；logout 落真实 user_id，§5.2）',
    create_time    DATETIME(6)  NOT NULL COMMENT '创建时间（UTC，listener 填）',
    tenant_id      BIGINT       NOT NULL COMMENT '租户 id（Flex insert 覆写/SELECT 过滤，§5.2）',
    PRIMARY KEY (info_id),
    KEY idx_logininfor_tenant (tenant_id),
    KEY idx_logininfor_login_time (login_time),
    KEY idx_logininfor_user_name (user_name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '登录日志表（§5.2，按租户隔离、按期物理清理）';
