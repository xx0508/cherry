package com.cherry.datascope;

import com.cherry.common.core.PageQuery;
import com.cherry.common.exception.BusinessException;
import com.cherry.framework.api.TenantContextHolder;
import com.cherry.framework.api.UserContext;
import com.cherry.framework.api.UserContextHolder;
import com.cherry.system.domain.SysUser;
import com.cherry.system.service.SysUserService;
import com.mybatisflex.core.paginate.Page;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * P4 数据范围集成测试（§5.4/§13 P4 检查点）。真实 MySQL + 全局注册的 {@code DataScopeDialect}：
 * 经 {@link UserContextHolder} 推送合成 {@link UserContext}（非超管、data_scope 5/3）+ {@link TenantContextHolder}
 * 绑定租户，直调 {@link SysUserService}（绕过 @PreAuthorize/login，聚焦 dialect 单表 SELECT 注入 + 查后改）。
 *
 * <p>检查点：
 * <ul>
 *   <li>仅本人(5)：{@code create_by = userId} 过滤生效（只见自己创建的用户）。</li>
 *   <li>本部门(3)：{@code dept_id IN(deptIdSet)} 过滤生效（只见本部门）。</li>
 *   <li>不同角色看不同数据：SELF 视图 ≠ DEPT 视图。</li>
 *   <li>越权改/删经查后改前置 select 返回 404：DEPT 角色改/删他部门用户 -> {@code loadById} 被 dialect 过滤返 null -> 404。</li>
 *   <li>多租户隔离：tenant1 用户列表不含 tenant2 用户（TenantFactory 自动过滤，与 datascope 正交叠加，§5.4）。</li>
 * </ul>
 * null UserContext fail-closed 抛 {@code DataScopeContextRequiredException} 见 {@link DataScopeResolverTest}（单元）。
 */
@SpringBootTest
@ActiveProfiles("dev")
@EnabledIfSystemProperty(named = "cherry.test.realmysql", matches = "true")
class CherryDataScopeFlowTest {

    private static final long TENANT_1 = 1L;
    private static final long DEPT_A = 99001L;
    private static final long DEPT_B = 99002L;

    private static final long U_SELF = 90001L;    // 仅本人角色操作者
    private static final long U_DEPT = 90002L;    // 本部门角色操作者

    // U_SELF 创建的用户（create_by = U_SELF）：deptA / deptB 各一
    private static final long T_SELF_A = 91001L;
    private static final long T_SELF_B = 91002L;
    // 系统创建的用户（create_by = 1）：deptA / deptB 各一
    private static final long T_OTHER_A = 92001L;
    private static final long T_OTHER_B = 92002L;
    // tenant2 用户（deptA，多租户隔离用）
    private static final long T_TENANT2 = 93001L;

    @Autowired
    SysUserService userService;
    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        // 操作者（deptA；create_by=1，SELF 视图不应见自己）
        insertUser(U_SELF, TENANT_1, DEPT_A, "p4_uself", 1L);
        insertUser(U_DEPT, TENANT_1, DEPT_A, "p4_udept", 1L);
        // U_SELF 创建的目标用户
        insertUser(T_SELF_A, TENANT_1, DEPT_A, "p4_tself_a", U_SELF);
        insertUser(T_SELF_B, TENANT_1, DEPT_B, "p4_tself_b", U_SELF);
        // 系统创建的目标用户
        insertUser(T_OTHER_A, TENANT_1, DEPT_A, "p4_tother_a", 1L);
        insertUser(T_OTHER_B, TENANT_1, DEPT_B, "p4_tother_b", 1L);
        // tenant2 用户（deptA；ALL+tenant1 视图应排除）
        insertUser(T_TENANT2, 2L, DEPT_A, "p4_tt2", 1L);
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM sys_user WHERE id IN (?,?,?,?,?,?,?)",
                U_SELF, U_DEPT, T_SELF_A, T_SELF_B, T_OTHER_A, T_OTHER_B, T_TENANT2);
    }

    // ---------------- 仅本人(5)：create_by = userId ----------------

    @Test
    void self_scope_filters_by_create_by() {
        Page<SysUser> page = listAs(ctx(U_SELF, 5, Set.of()), TENANT_1);
        Set<Long> ids = ids(page);
        assertThat(ids).as("SELF 须见自己创建的用户").contains(T_SELF_A, T_SELF_B);
        assertThat(ids).as("SELF 不应见他人创建的用户（create_by != userId）")
                .doesNotContain(T_OTHER_A, T_OTHER_B, U_SELF, U_DEPT);
    }

    // ---------------- 本部门(3)：dept_id IN(deptIdSet) ----------------

    @Test
    void dept_scope_filters_by_dept_id() {
        Page<SysUser> page = listAs(ctx(U_DEPT, 3, Set.of(DEPT_A)), TENANT_1);
        Set<Long> ids = ids(page);
        assertThat(ids).as("DEPT 须见本部门(deptA)用户")
                .contains(U_SELF, U_DEPT, T_SELF_A, T_OTHER_A);
        assertThat(ids).as("DEPT 不应见他部门(deptB)用户")
                .doesNotContain(T_SELF_B, T_OTHER_B);
    }

    // ---------------- 不同角色看不同数据 ----------------

    @Test
    void different_roles_see_different_data() {
        Set<Long> selfView = ids(listAs(ctx(U_SELF, 5, Set.of()), TENANT_1));
        Set<Long> deptView = ids(listAs(ctx(U_DEPT, 3, Set.of(DEPT_A)), TENANT_1));
        assertThat(selfView).as("SELF 视图 ≠ DEPT 视图").isNotEqualTo(deptView);
        // SELF 见 T_SELF_B（deptB、自己创建），DEPT 不见 T_SELF_B（deptB）-> 差异锚点
        assertThat(selfView).contains(T_SELF_B);
        assertThat(deptView).doesNotContain(T_SELF_B);
    }

    // ---------------- 越权改/删经查后改前置 select 返回 404 ----------------

    @Test
    void unauthorized_update_returns_404() {
        // U_DEPT(deptA) 改 T_OTHER_B(deptB) -> loadById 被 dept 过滤返 null -> 404
        runAs(ctx(U_DEPT, 3, Set.of(DEPT_A)), () ->
                assertThatThrownBy(() -> userService.update(T_OTHER_B, null, "hacked", null, null, null, null, null))
                        .isInstanceOf(BusinessException.class)
                        .satisfies(e -> assertThat(((BusinessException) e).status()).isEqualTo(404)));
    }

    @Test
    void unauthorized_delete_returns_404() {
        runAs(ctx(U_DEPT, 3, Set.of(DEPT_A)), () ->
                assertThatThrownBy(() -> userService.delete(List.of(T_OTHER_B)))
                        .isInstanceOf(BusinessException.class)
                        .satisfies(e -> assertThat(((BusinessException) e).status()).isEqualTo(404)));
    }

    // ---------------- 多租户隔离（TenantFactory 自动过滤，与 datascope 正交叠加） ----------------

    @Test
    void multi_tenant_isolation() {
        // ALL scope + tenant1：唯一过滤为 tenant_id=1，T_TENANT2(tenant2) 须被排除
        Page<SysUser> page = listAs(ctx(U_DEPT, 1, Set.of()), TENANT_1);
        Set<Long> ids = ids(page);
        assertThat(ids).as("tenant1 用户列表不含 tenant2 用户").doesNotContain(T_TENANT2);
    }

    // ---------------- helpers ----------------

    /** 推送 UserContext + 绑定租户调 selectPage（绕过 @PreAuthorize/login，直测 dialect 注入） */
    private Page<SysUser> listAs(UserContext uc, long tenantId) {
        UserContextHolder.set(uc);
        try {
            return TenantContextHolder.runAsTenant(tenantId, () ->
                    userService.selectPage(pageQuery(), null, null, null));
        } finally {
            UserContextHolder.clear();
        }
    }

    /** 推送 UserContext + 绑定租户执行动作（无返回值） */
    private void runAs(UserContext uc, Runnable action) {
        UserContextHolder.set(uc);
        try {
            TenantContextHolder.runAsTenant(TENANT_1, () -> {
                action.run();
                return null;
            });
        } finally {
            UserContextHolder.clear();
        }
    }

    private static PageQuery pageQuery() {
        PageQuery pq = new PageQuery();
        pq.setPageNum(1);
        pq.setPageSize(100);
        return pq;
    }

    private static Set<Long> ids(Page<SysUser> page) {
        return page.getRecords().stream().map(SysUser::getId).collect(Collectors.toSet());
    }

    private static UserContext ctx(long userId, int dataScope, Set<Long> deptIdSet) {
        return new UserContext(userId, TENANT_1, "tester", DEPT_A, deptIdSet, dataScope, Set.of(), Set.of(), false);
    }

    private void insertUser(long id, long tenantId, long deptId, String name, long createBy) {
        jdbc.update("INSERT INTO sys_user (id, tenant_id, dept_id, user_name, nick_name, status, " +
                        "create_by, update_by, create_time, update_time, deleted, version) " +
                        "VALUES (?,?,?,?,?,0,?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),0,0)",
                id, tenantId, deptId, name, name, createBy, createBy);
    }
}
