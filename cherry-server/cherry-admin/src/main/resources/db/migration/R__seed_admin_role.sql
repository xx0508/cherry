-- ============================================================================
-- R__seed_admin_role：平台超管角色（tenant_id=1，role_key=admin 命中平台租户门槛即超管，§6.2）+ 角色授权全菜单 + admin 用户绑定。
--   可重复迁移：ON DUPLICATE KEY UPDATE re-sync。角色 id=1（固定小 id，雪花大数无撞，§5.3）。
--   超管判定须 tenantId 命中 cherry.security.platform-tenant-id（默认 1）+ role_key 命中 super-admin-role-key（默认 admin），
--   故租户管理员角色即便同名键亦不触发跨租户超管（§5.3 onboarding：租户管理员 role_key 须非 admin、如 tenant_admin）。
-- ============================================================================
-- 平台超管角色
INSERT INTO sys_role (id, tenant_id, role_name, role_key, role_sort, data_scope,
                     menu_check_strictly, dept_check_strictly, status,
                     create_by, update_by, create_time, update_time, deleted, version)
VALUES (1, 1, '超级管理员', 'admin', 1, 1, 1, 1, 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0)
ON DUPLICATE KEY UPDATE
    role_name = VALUES(role_name), data_scope = VALUES(data_scope), status = VALUES(status),
    menu_check_strictly = VALUES(menu_check_strictly), dept_check_strictly = VALUES(dept_check_strictly);

-- admin(id=2) 绑定超管角色(id=1)
INSERT INTO sys_user_role (id, tenant_id, user_id, role_id, create_by, update_by, create_time, update_time, deleted, version)
VALUES (1, 1, 2, 1, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0)
ON DUPLICATE KEY UPDATE role_id = VALUES(role_id);

-- 超管角色(id=1) 授权路由菜单（seed M/C 菜单 1-8, 100-103）。
--   F 按钮权限码(1001-1064, §8) **不授予超管角色**：超管经 @pms 短路放行、不读 perms（§6.2），
--   授权仅为非超管角色消费；故超管 perms 仅含 :list（路由菜单 perms），CRUD 按钮 perms 缺省仍短路放行。
INSERT INTO sys_role_menu (id, tenant_id, role_id, menu_id, create_by, update_by, create_time, update_time, deleted, version)
VALUES
    (11, 1, 1, 1,   1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (12, 1, 1, 2,   1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (13, 1, 1, 3,   1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (14, 1, 1, 4,   1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (15, 1, 1, 5,   1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (16, 1, 1, 6,   1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (17, 1, 1, 7,   1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (22, 1, 1, 8,   1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (18, 1, 1, 100, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (19, 1, 1, 101, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (20, 1, 1, 102, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (21, 1, 1, 103, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0)
ON DUPLICATE KEY UPDATE menu_id = VALUES(menu_id);
