-- ============================================================================
-- R__seed_dict：默认字典（全局共享，无 tenant_id，§5.3）。dict_type + dict_data。
--   可重复迁移：ON DUPLICATE KEY UPDATE re-sync。自定义字典用新 id（§5.3）。
--   P1 最小集（用户性别/状态/是否）；P3 起随业务补。
-- ============================================================================

-- sys_dict_type
INSERT INTO sys_dict_type (id, dict_name, dict_type, status, create_by, update_by, create_time, update_time, deleted, version)
VALUES
    (1, '用户性别', 'sys_user_sex',        0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (2, '状态',     'sys_normal_disable',  0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (3, '是否',     'sys_yes_no',           0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0)
ON DUPLICATE KEY UPDATE dict_name = VALUES(dict_name), status = VALUES(status);

-- sys_dict_data
INSERT INTO sys_dict_data (id, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status,
                           create_by, update_by, create_time, update_time, deleted, version)
VALUES
    (1, 1, '男',    '0', 'sys_user_sex',       '', 'primary', 1, 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (2, 2, '女',    '1', 'sys_user_sex',       '', 'danger',  0, 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (3, 3, '未知',  '2', 'sys_user_sex',       '', 'info',    0, 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (4, 1, '正常',  '0', 'sys_normal_disable', '', 'success', 1, 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (5, 2, '停用',  '1', 'sys_normal_disable', '', 'danger',  0, 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (6, 1, '是',    'Y', 'sys_yes_no',         '', 'primary', 1, 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0),
    (7, 2, '否',    'N', 'sys_yes_no',         '', 'info',    0, 0, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), 0, 0)
ON DUPLICATE KEY UPDATE
    dict_sort = VALUES(dict_sort), dict_label = VALUES(dict_label), dict_value = VALUES(dict_value),
    list_class = VALUES(list_class), is_default = VALUES(is_default), status = VALUES(status);
