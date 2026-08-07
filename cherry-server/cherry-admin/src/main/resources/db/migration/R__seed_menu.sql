-- ============================================================================
-- R__seed_menu：默认菜单树（全局共享，无 tenant_id，§5.3）。
--   可重复迁移（Flyway 校验和变更即重跑）：ON DUPLICATE KEY UPDATE re-sync seed 字段。
--   约定（§5.3）：勿手工编辑 seed 行；自定义菜单用新 id（雪花大数、不与 seed 固定小 id 撞）。
--   menu_type：M目录 C菜单 F按钮（§5.2）。
--   P1 最小树（系统管理 + 系统监控）；P3 起随功能补按钮(F)节点（query/add/edit/remove/export 等 perms）。
--   P7：补 system/app（开放接口应用管理，§8/§9）；移除 monitor/online（不在 §9 视图清单、无后端端点）。
-- ============================================================================
-- 移除历史 seed 行 monitor/online（id=101 及其 perms；§9 monitor 仅 operlog/logininfor）。
DELETE FROM sys_menu WHERE id = 101 OR perms LIKE 'monitor:online:%';

INSERT INTO sys_menu (id, parent_id, menu_name, order_num, path, component, menu_type, visible, status, perms, icon, is_cache,
                      create_by, update_by, create_time, update_time, deleted, version)
VALUES
    (1,   0,   '系统管理', 1, '/system',  NULL,                 'M', 0, 0, '',                  'system',  0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (2,   1,   '用户管理', 1, 'user',     'system/user/index',  'C', 0, 0, 'system:user:list',  'user',    0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (3,   1,   '角色管理', 2, 'role',     'system/role/index',  'C', 0, 0, 'system:role:list',  'peoples', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (4,   1,   '菜单管理', 3, 'menu',     'system/menu/index',  'C', 0, 0, 'system:menu:list',  'tree-table', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (5,   1,   '部门管理', 4, 'dept',     'system/dept/index',  'C', 0, 0, 'system:dept:list',  'tree',    0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (6,   1,   '字典管理', 5, 'dict',     'system/dict/index',  'C', 0, 0, 'system:dict:list',  'dict',    0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (7,   1,   '参数设置', 6, 'config',   'system/config/index','C', 0, 0, 'system:config:list','edit',    0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (8,   1,   '租户管理', 7, 'tenant',   'system/tenant/index', 'C', 0, 0, 'system:tenant:list','tree',    0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (9,   1,   '应用管理', 8, 'app',      'system/app/index',   'C', 0, 0, 'system:app:list',   'app',     0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (100, 0,   '系统监控', 2, '/monitor', NULL,                 'M', 0, 0, '',                  'monitor', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (102, 100, '操作日志', 2, 'operlog',  'monitor/operlog/index','C',0, 0, 'monitor:operlog:list','form',   0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (103, 100, '登录日志', 3, 'logininfor','monitor/logininfor/index','C',0,0,'monitor:logininfor:list','logininfor',0,1,1,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),0,0),
    -- F 按钮（P3a-3，§8 功能权限码；perms 供非超管角色按需授权。超管 @pms 短路、不依赖 perms 授权，§6.2；
    --   treeselect 复用 :query、不单列按钮，§8）。F 按钮 component=NULL/path=''/menu_type='F'。
    --   用户(user,2)
    (1001, 2, '查询',     1, '', NULL, 'F', 0, 0, 'system:user:query',        '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1002, 2, '新增',     2, '', NULL, 'F', 0, 0, 'system:user:add',         '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1003, 2, '修改',     3, '', NULL, 'F', 0, 0, 'system:user:edit',        '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1004, 2, '删除',     4, '', NULL, 'F', 0, 0, 'system:user:remove',      '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1005, 2, '重置密码', 5, '', NULL, 'F', 0, 0, 'system:user:resetPwd',    '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1006, 2, '修改状态', 6, '', NULL, 'F', 0, 0, 'system:user:changeStatus','#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    -- 角色(role,3)
    (1011, 3, '查询',     1, '', NULL, 'F', 0, 0, 'system:role:query',        '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1012, 3, '新增',     2, '', NULL, 'F', 0, 0, 'system:role:add',         '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1013, 3, '修改',     3, '', NULL, 'F', 0, 0, 'system:role:edit',        '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1014, 3, '删除',     4, '', NULL, 'F', 0, 0, 'system:role:remove',      '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1015, 3, '修改状态', 5, '', NULL, 'F', 0, 0, 'system:role:changeStatus','#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1016, 3, '数据权限', 6, '', NULL, 'F', 0, 0, 'system:role:dataScope',   '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    -- 菜单(menu,4)
    (1021, 4, '查询', 1, '', NULL, 'F', 0, 0, 'system:menu:query',   '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1022, 4, '新增', 2, '', NULL, 'F', 0, 0, 'system:menu:add',    '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1023, 4, '修改', 3, '', NULL, 'F', 0, 0, 'system:menu:edit',   '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1024, 4, '删除', 4, '', NULL, 'F', 0, 0, 'system:menu:remove', '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    -- 部门(dept,5)
    (1031, 5, '查询', 1, '', NULL, 'F', 0, 0, 'system:dept:query',   '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1032, 5, '新增', 2, '', NULL, 'F', 0, 0, 'system:dept:add',    '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1033, 5, '修改', 3, '', NULL, 'F', 0, 0, 'system:dept:edit',   '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1034, 5, '删除', 4, '', NULL, 'F', 0, 0, 'system:dept:remove', '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    -- 字典(dict,6)
    (1041, 6, '查询',     1, '', NULL, 'F', 0, 0, 'system:dict:query',        '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1042, 6, '新增',     2, '', NULL, 'F', 0, 0, 'system:dict:add',         '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1043, 6, '修改',     3, '', NULL, 'F', 0, 0, 'system:dict:edit',        '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1044, 6, '删除',     4, '', NULL, 'F', 0, 0, 'system:dict:remove',      '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1045, 6, '刷新缓存', 5, '', NULL, 'F', 0, 0, 'system:dict:refreshCache','#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    -- 配置(config,7)
    (1051, 7, '查询',     1, '', NULL, 'F', 0, 0, 'system:config:query',        '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1052, 7, '新增',     2, '', NULL, 'F', 0, 0, 'system:config:add',         '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1053, 7, '修改',     3, '', NULL, 'F', 0, 0, 'system:config:edit',        '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1054, 7, '删除',     4, '', NULL, 'F', 0, 0, 'system:config:remove',      '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1055, 7, '刷新缓存', 5, '', NULL, 'F', 0, 0, 'system:config:refreshCache','#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    -- 租户(tenant,8)
    (1061, 8, '查询', 1, '', NULL, 'F', 0, 0, 'system:tenant:query',   '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1062, 8, '新增', 2, '', NULL, 'F', 0, 0, 'system:tenant:add',    '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1063, 8, '修改', 3, '', NULL, 'F', 0, 0, 'system:tenant:edit',   '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1064, 8, '删除', 4, '', NULL, 'F', 0, 0, 'system:tenant:remove', '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    -- 应用(app,9) - P7 §8 开放接口应用管理
    (1091, 9, '查询',     1, '', NULL, 'F', 0, 0, 'system:app:query',        '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1092, 9, '新增',     2, '', NULL, 'F', 0, 0, 'system:app:add',         '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1093, 9, '修改',     3, '', NULL, 'F', 0, 0, 'system:app:edit',        '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1094, 9, '删除',     4, '', NULL, 'F', 0, 0, 'system:app:remove',      '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1095, 9, '重置密钥', 5, '', NULL, 'F', 0, 0, 'system:app:resetSecret', '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1096, 9, '授权',     6, '', NULL, 'F', 0, 0, 'system:app:auth',        '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    -- 操作日志(operlog,102) - P4 §8 监控功能权限码
    (1071, 102, '查询', 1, '', NULL, 'F', 0, 0, 'monitor:operlog:query',  '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1072, 102, '删除', 2, '', NULL, 'F', 0, 0, 'monitor:operlog:remove', '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1073, 102, '清空', 3, '', NULL, 'F', 0, 0, 'monitor:operlog:clean',  '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    -- 登录日志(logininfor,103) - P4 §8 监控功能权限码
    (1081, 103, '查询', 1, '', NULL, 'F', 0, 0, 'monitor:logininfor:query',  '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1082, 103, '删除', 2, '', NULL, 'F', 0, 0, 'monitor:logininfor:remove', '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1083, 103, '清空', 3, '', NULL, 'F', 0, 0, 'monitor:logininfor:clean',  '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (1084, 103, '强退', 4, '', NULL, 'F', 0, 0, 'monitor:logininfor:unlock', '#', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0)
ON DUPLICATE KEY UPDATE
    menu_name = VALUES(menu_name), order_num = VALUES(order_num), path = VALUES(path),
    component = VALUES(component), menu_type = VALUES(menu_type), visible = VALUES(visible),
    status = VALUES(status), perms = VALUES(perms), icon = VALUES(icon), is_cache = VALUES(is_cache);
