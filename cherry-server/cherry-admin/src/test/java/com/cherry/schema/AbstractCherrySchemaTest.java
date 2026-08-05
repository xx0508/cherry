package com.cherry.schema;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P1 schema + 种子验证基类（§13 P1 检查点：建表+种子+架构测试绿）。共享断言；子类提供数据源：
 * <ul>
 *   <li>{@link CherrySchemaMysqlTest}：真实 MySQL（dev profile，{@code -Dcherry.test.realmysql=true} + DB_PASSWORD env）。</li>
 *   <li>{@link CherrySchemaContainerTest}：Testcontainers MySQL 9.1（{@code @Testcontainers(disabledWithoutDocker=true)}
 *       本地无 Docker 自动 skip、CI 跑）。</li>
 * </ul>
 * 验证项：Flyway V1__init 应用 / 11 表建成 / 共享表无 tenant_id·per-tenant 表 tenant_id NOT NULL（§5.1 不变量）/
 * 默认租户+__system__+admin+超管角色+菜单+字典种子。
 */
abstract class AbstractCherrySchemaTest {

    @Autowired
    protected JdbcTemplate jdbc;

    // ---- Flyway ----

    @Test
    void flyway_v1_init_applied() {
        Integer cnt = jdbc.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = 1 AND type = 'SQL' AND version = '1'",
                Integer.class);
        assertThat(cnt).as("V1__init 已成功应用").isGreaterThanOrEqualTo(1);
    }

    // ---- 表建成 ----

    @Test
    void core_tables_created() {
        for (String t : List.of("sys_tenant", "sys_user", "sys_dept", "sys_role", "sys_menu",
                "sys_user_role", "sys_role_menu", "sys_role_dept", "sys_dict_type", "sys_dict_data", "sys_config")) {
            assertThat(tableExists(t)).as("表 %s 已建成", t).isTrue();
        }
    }

    // ---- §5.1 不变量：共享表无 tenant_id / per-tenant 表 tenant_id NOT NULL ----

    @Test
    void shared_tables_have_no_tenant_id() {
        for (String t : List.of("sys_tenant", "sys_menu", "sys_dict_type", "sys_dict_data", "sys_config")) {
            assertThat(columnExists(t, "tenant_id"))
                    .as("共享表 %s 无 tenant_id 列（跨租户共用，§5.1）", t).isFalse();
        }
    }

    @Test
    void per_tenant_tables_have_tenant_id_not_null() {
        for (String t : List.of("sys_user", "sys_dept", "sys_role", "sys_user_role", "sys_role_menu", "sys_role_dept")) {
            assertThat(columnExists(t, "tenant_id"))
                    .as("per-tenant 表 %s 含 tenant_id 列（§5.1）", t).isTrue();
            assertThat(isNullable(t, "tenant_id"))
                    .as("per-tenant 表 %s.tenant_id NOT NULL（§5.1）", t).isFalse();
        }
    }

    @Test
    void audit_columns_not_null_on_base_entity_tables() {
        for (String t : List.of("sys_tenant", "sys_user", "sys_menu")) {
            for (String c : List.of("create_by", "update_by", "create_time", "update_time")) {
                assertThat(isNullable(t, c))
                        .as("%s.%s NOT NULL（审计字段 listener 填、不填 null，§5.1）", t, c).isFalse();
            }
        }
    }

    // ---- V2__session（§4.2）：sys_token / sys_refresh_token ----

    @Test
    void flyway_v2_session_applied() {
        Integer cnt = jdbc.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = 1 AND type = 'SQL' AND version = '2'",
                Integer.class);
        assertThat(cnt).as("V2__session 已成功应用").isGreaterThanOrEqualTo(1);
    }

    @Test
    void session_tables_created() {
        for (String t : List.of("sys_token", "sys_refresh_token")) {
            assertThat(tableExists(t)).as("会话表 %s 已建成（V2__session，§4.2）", t).isTrue();
        }
    }

    @Test
    void session_tables_have_tenant_id_not_null() {
        for (String t : List.of("sys_token", "sys_refresh_token")) {
            assertThat(columnExists(t, "tenant_id"))
                    .as("会话表 %s 含 tenant_id 列（BaseAuditEntity，§4.2/§5.1）", t).isTrue();
            assertThat(isNullable(t, "tenant_id"))
                    .as("会话表 %s.tenant_id NOT NULL（Flex insert 覆写、guard 哨兵校验，§4.2）", t).isFalse();
        }
    }

    @Test
    void session_tables_audit_not_null_and_no_softdelete() {
        for (String t : List.of("sys_token", "sys_refresh_token")) {
            // BaseAuditEntity：仅 create_by/create_time（写一次读多、无 update_by，§5.1）
            for (String c : List.of("create_by", "create_time")) {
                assertThat(isNullable(t, c))
                        .as("%s.%s NOT NULL（审计 listener 填，§5.1）", t, c).isFalse();
            }
            // 无 deleted/version（不走软删/乐观锁、按期物理清理，§5.1）
            assertThat(columnExists(t, "deleted"))
                    .as("会话表 %s 无 deleted 列（BaseAuditEntity 不走软删，§5.1）", t).isFalse();
            assertThat(columnExists(t, "version"))
                    .as("会话表 %s 无 version 列（BaseAuditEntity 无乐观锁，§5.1）", t).isFalse();
        }
    }

    @Test
    void sys_token_has_revoked_default_and_indexes() {
        assertThat(columnExists("sys_token", "revoked")).as("sys_token.revoked 撤销位（§4.2）").isTrue();
        assertThat(jdbc.queryForObject(
                "SELECT COLUMN_DEFAULT FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_token' AND COLUMN_NAME = 'revoked'",
                String.class)).as("sys_token.revoked DEFAULT 0（有效，§4.2）").contains("0");
        // 索引存在性（user_id kick 枚举 / refresh_id 反查 / expires_at 期清理，§4.2）
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_token' AND INDEX_NAME = 'idx_token_user'",
                Integer.class)).as("idx_token_user（kick by user_id，§4.2）").isGreaterThan(0);
    }

    // ---- 种子 ----

    @Test
    void default_tenant_seeded() {
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_tenant WHERE id = 1 AND status = 0 AND deleted = 0", Integer.class))
                .as("默认租户 id=1（DEFAULT_TENANT_ID，§5.3）").isEqualTo(1);
    }

    @Test
    void system_user_seeded() {
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE id = 1 AND user_name = '__system__' AND password IS NULL AND deleted = 0",
                Integer.class)).as("__system__ 账号 id=1（无密码哈希、拒发 token，§5.3）").isEqualTo(1);
    }

    @Test
    void admin_seeded_with_bcrypt() {
        String hash = jdbc.queryForObject(
                "SELECT password FROM sys_user WHERE id = 2 AND user_name = 'admin' AND deleted = 0", String.class);
        assertThat(hash).as("admin 账号 id=2（admin123 BCrypt，§5.3）")
                .isNotNull().startsWith("$2a$10$");
    }

    @Test
    void super_admin_role_seeded() {
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_role WHERE id = 1 AND tenant_id = 1 AND role_key = 'admin' AND data_scope = 1 AND deleted = 0",
                Integer.class)).as("平台超管角色 role_key=admin tenant_id=1（§6.2）").isEqualTo(1);
    }

    @Test
    void admin_role_binding_seeded() {
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user_role WHERE user_id = 2 AND role_id = 1 AND tenant_id = 1 AND deleted = 0",
                Integer.class)).as("admin(id=2) 绑定超管角色(id=1)，R__seed_admin_role").isEqualTo(1);
    }

    @Test
    void role_menu_grants_seeded() {
        Integer cnt = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_role_menu WHERE role_id = 1 AND tenant_id = 1 AND deleted = 0", Integer.class);
        assertThat(cnt).as("超管角色授权菜单数（>=11 seed 菜单）").isGreaterThanOrEqualTo(11);
    }

    @Test
    void menus_seeded() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_menu WHERE deleted = 0", Integer.class))
                .as("默认菜单树（R__seed_menu，>=11）").isGreaterThanOrEqualTo(11);
    }

    @Test
    void dicts_seeded() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_dict_type WHERE deleted = 0", Integer.class))
                .as("默认字典类型（R__seed_dict，>=3）").isGreaterThanOrEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_dict_data WHERE deleted = 0", Integer.class))
                .as("默认字典数据（>=7）").isGreaterThanOrEqualTo(7);
    }

    // ---- helpers ----

    private boolean tableExists(String table) {
        return 0 != jdbc.queryForObject(
                "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?",
                Integer.class, table);
    }

    private boolean columnExists(String table, String column) {
        return 0 != jdbc.queryForObject(
                "SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?",
                Integer.class, table, column);
    }

    private boolean isNullable(String table, String column) {
        return "YES".equals(jdbc.queryForObject(
                "SELECT IS_NULLABLE FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?",
                String.class, table, column));
    }
}
