package com.cherry.datascope;

import com.cherry.framework.api.CurrentUserProvider;
import com.cherry.framework.api.UserContext;
import com.cherry.framework.datascope.DataScopeContextRequiredException;
import com.cherry.framework.datascope.DataScopeResolver;
import com.mybatisflex.core.query.QueryCondition;
import com.mybatisflex.core.query.QueryTable;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * P4 数据范围解析器单测（§5.4/§16 不变量 a）。纯逻辑、无 Spring/DB：
 * <ul>
 *   <li>null {@link UserContext} fail-closed -> {@link DataScopeContextRequiredException}（§5.4/§16，不退化为见全量）。</li>
 *   <li>{@code resolveCondition}：ALL/system 短路(null)；SELF(5)->{@code create_by}；dept(2/3/4)->{@code dept_id IN(..)}；
 *       空部门集 -> {@code 1=0} 命中零行（fail-closed）。</li>
 *   <li>{@code resolveDeptIds}：ALL->null(不限)；无上下文->抛。</li>
 * </ul>
 * dialeg→QueryWrapper 端到端注入见 {@code CherryDataScopeFlowTest}（真实 DB）。
 */
class DataScopeResolverTest {

    private static final QueryTable SYS_USER = new QueryTable("sys_user");

    private static DataScopeResolver resolver(UserContext uc) {
        CurrentUserProvider provider = () -> uc;
        return new DataScopeResolver(provider);
    }

    // ---------------- §16 不变量 a：null UserContext fail-closed ----------------

    @Test
    void requireContext_null_throws_fail_closed() {
        DataScopeResolver r = new DataScopeResolver(() -> null);
        assertThatThrownBy(r::requireContext)
                .isInstanceOf(DataScopeContextRequiredException.class)
                .hasMessageContaining("UserContext");
    }

    @Test
    void resolveDeptIds_null_throws_fail_closed() {
        DataScopeResolver r = new DataScopeResolver(() -> null);
        assertThatThrownBy(r::resolveDeptIds)
                .isInstanceOf(DataScopeContextRequiredException.class);
    }

    // ---------------- resolveCondition：短路 ----------------

    @Test
    void all_scope_short_circuits_to_null_condition() {
        UserContext uc = uc(UserContext.DATA_SCOPE_ALL, Set.of());
        assertThat(resolver(uc).resolveCondition(uc, SYS_USER)).isNull();
    }

    @Test
    void system_scope_short_circuits_to_null_condition() {
        UserContext uc = UserContext.systemScope();
        assertThat(resolver(uc).resolveCondition(uc, SYS_USER)).isNull();
    }

    @Test
    void authLookup_scope_short_circuits_to_null_condition() {
        // auth-lookup 作用域 dataScope=ALL 短路 sys_user 单表查询（§16 不变量 b）
        UserContext uc = UserContext.authLookupScope();
        assertThat(resolver(uc).resolveCondition(uc, SYS_USER)).isNull();
    }

    // ---------------- resolveCondition：仅本人(5)->create_by ----------------

    @Test
    void self_scope_injects_create_by_eq_userId() {
        UserContext uc = uc(5, Set.of());   // userId=7L
        QueryCondition cond = resolver(uc).resolveCondition(uc, SYS_USER);
        assertThat(cond).as("SELF 须注 create_by 条件、非短路").isNotNull();
        assertThat(cond.toString()).contains("create_by");
    }

    // ---------------- resolveCondition：dept 维度(2/3/4)->dept_id IN ----------------

    @Test
    void dept_scope_injects_dept_id_in_set() {
        UserContext uc = uc(3, Set.of(100L, 200L));
        QueryCondition cond = resolver(uc).resolveCondition(uc, SYS_USER);
        assertThat(cond).as("dept 维度须注 dept_id 条件、非短路").isNotNull();
        assertThat(cond.toString()).contains("dept_id");
    }

    @Test
    void dept_scope_empty_set_yields_one_equals_zero_fail_closed() {
        // data_scope=3/4 用户无 dept_id / data_scope=2 角色未配部门 -> 空集命中零行（§5.4）
        UserContext uc = uc(3, Set.of());
        QueryCondition cond = resolver(uc).resolveCondition(uc, SYS_USER);
        assertThat(cond).as("空部门集须落 1=0 fail-closed、非 null 短路").isNotNull();
        String sql = cond.toString().replaceAll("\\s+", "");
        assertThat(sql).contains("1=0");
    }

    // ---------------- resolveDeptIds：业务代码路径 ----------------

    @Test
    void resolveDeptIds_all_returns_null_unlimited() {
        UserContext uc = uc(UserContext.DATA_SCOPE_ALL, Set.of());
        assertThat(resolver(uc).resolveDeptIds()).isNull();
    }

    @Test
    void resolveDeptIds_dept_returns_deptIdSet() {
        UserContext uc = uc(3, Set.of(100L, 200L));
        assertThat(resolver(uc).resolveDeptIds()).containsExactlyInAnyOrder(100L, 200L);
    }

    // ---------------- helpers ----------------

    /** 构造非系统作用域 UserContext（userId=7L/tenant=1L/deptId=100L），dataScope + deptIdSet 可变 */
    private static UserContext uc(int dataScope, Set<Long> deptIdSet) {
        return new UserContext(7L, 1L, "tester", 100L, deptIdSet, dataScope, Set.of(), Set.of(), false);
    }
}
