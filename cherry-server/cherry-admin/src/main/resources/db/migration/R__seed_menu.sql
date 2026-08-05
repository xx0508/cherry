-- ============================================================================
-- R__seed_menu：默认菜单树（全局共享，无 tenant_id，§5.3）。
--   可重复迁移（Flyway 校验和变更即重跑）：ON DUPLICATE KEY UPDATE re-sync seed 字段。
--   约定（§5.3）：勿手工编辑 seed 行；自定义菜单用新 id（雪花大数、不与 seed 固定小 id 撞）。
--   menu_type：M目录 C菜单 F按钮（§5.2）。
--   P1 最小树（系统管理 + 系统监控）；P3 起随功能补按钮(F)节点（query/add/edit/remove/export 等 perms）。
-- ============================================================================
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
    (100, 0,   '系统监控', 2, '/monitor', NULL,                 'M', 0, 0, '',                  'monitor', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (101, 100, '在线用户', 1, 'online',   'monitor/online/index','C', 0, 0, 'monitor:online:list','online', 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (102, 100, '操作日志', 2, 'operlog',  'monitor/operlog/index','C',0, 0, 'monitor:operlog:list','form',   0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (103, 100, '登录日志', 3, 'logininfor','monitor/logininfor/index','C',0,0,'monitor:logininfor:list','logininfor',0,1,1,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),0,0)
ON DUPLICATE KEY UPDATE
    menu_name = VALUES(menu_name), order_num = VALUES(order_num), path = VALUES(path),
    component = VALUES(component), menu_type = VALUES(menu_type), visible = VALUES(visible),
    status = VALUES(status), perms = VALUES(perms), icon = VALUES(icon), is_cache = VALUES(is_cache);
