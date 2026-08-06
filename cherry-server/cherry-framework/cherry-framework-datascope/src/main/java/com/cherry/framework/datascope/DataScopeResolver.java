package com.cherry.framework.datascope;

import com.cherry.framework.api.CurrentUserProvider;
import com.cherry.framework.api.UserContext;
import com.mybatisflex.core.query.QueryColumn;
import com.mybatisflex.core.query.QueryCondition;
import com.mybatisflex.core.query.QueryTable;
import com.mybatisflex.core.query.RawQueryCondition;

import java.util.Set;

/**
 * 数据范围解析器（§5.4，framework-datascope）。纯逻辑消费 {@link UserContext}（不查库），
 * 经 {@link CurrentUserProvider} 取上下文。
 *
 * <p>维度（§5.4 维度与策略，多角色取最宽在登录载入时已折算进 {@code UserContext.dataScope/deptIdSet}）：
 * <ul>
 *   <li>{@code dataScope=1(ALL)} 或 {@code system=true} -> 短路（{@link #resolveCondition} 返 null，不注条件）。</li>
 *   <li>{@code dataScope=5(SELF)} -> {@code create_by = userId}（非 dept 维度，create_by 在 BaseEntity）。</li>
 *   <li>{@code dataScope∈{2,3,4}} -> {@code dept_id IN (deptIdSet)}（空集 -> {@code 1 = 0} 命中零行，fail-closed）。</li>
 * </ul>
 *
 * <p>{@code deptIdSet} 由 {@code cherry-system} 的 {@code buildUserContext} 登录时载入（union 各 2/3/4 角色：
 * 2 取 {@code sys_role_dept}、3 取用户 {@code dept_id}、4 取 {@code dept_id} 子树，§5.4）；本解析器不查库、
 * 不依赖 {@code cherry-system}（与 §3.1 DAG 同口径）。
 */
public class DataScopeResolver {

    /** 仅本人维度列（create_by，BaseEntity 审计字段，非 dept 维度，§5.4） */
    private static final String SELF_COLUMN = "create_by";

    private final CurrentUserProvider currentUserProvider;

    public DataScopeResolver(CurrentUserProvider currentUserProvider) {
        this.currentUserProvider = currentUserProvider;
    }

    /**
     * 取当前用户上下文。<b>null 即抛 {@link DataScopeContextRequiredException}</b>（fail-closed，不退化为见全量，§5.4）。
     * 批处理/定时需全量经 {@code UserContextHolder.runAsSystem} opt-in；auth-lookup 由调用方推送 auth-lookup 作用域。
     */
    public UserContext requireContext() {
        UserContext uc = currentUserProvider.current();
        if (uc == null) {
            throw new DataScopeContextRequiredException(
                    "数据范围解析需 UserContext，当前为 null（批处理经 UserContextHolder.runAsSystem opt-in，§5.4）");
        }
        return uc;
    }

    /**
     * 解析数据范围注入条件（dialect 对单表非排除表调用）。
     *
     * @param table  查询表（构造 {@link QueryColumn} 用，与生成 TableDef 同构造方式、渲染一致）
     * @return 注入条件；{@code null} 表示短路（ALL/system，不注条件）
     */
    public QueryCondition resolveCondition(UserContext uc, QueryTable table) {
        // ALL/system 短路（调用方已判，此为防御性双检）
        if (uc.system() || uc.dataScope() == null || uc.dataScope() == UserContext.DATA_SCOPE_ALL) {
            return null;
        }
        if (uc.dataScope() == 5) {
            // 仅本人：create_by = userId（参数化 ? 绑定，§5.4）
            return new QueryColumn(table, SELF_COLUMN).eq(uc.userId());
        }
        // dept 维度 2/3/4：dept_id IN (deptIdSet)（参数化 ? 绑定）
        Set<Long> deptIds = uc.deptIdSet();
        if (deptIds == null || deptIds.isEmpty()) {
            // 无可见部门 -> 命中零行（fail-closed，§5.4：data_scope=3/4 用户无 dept_id / data_scope=2 角色未配部门）
            return new RawQueryCondition("1 = 0");
        }
        return new QueryColumn(table, DataScopeTables.SCOPE_COLUMN).in(deptIds);
    }

    /**
     * 业务代码路径（bulk/sys_dept treeselect）取当前用户可见 deptIdSet（§5.4 写侧/特殊走业务代码、不经 dialect）。
     *
     * @return {@code null} 表示不限（ALL/system，全量）；否则为可见部门集（空集表示无可见、命中零行）
     */
    public Set<Long> resolveDeptIds() {
        UserContext uc = requireContext();
        if (uc.system() || uc.dataScope() == null || uc.dataScope() == UserContext.DATA_SCOPE_ALL) {
            return null;   // 不限（全量）
        }
        return uc.deptIdSet() == null ? Set.of() : uc.deptIdSet();
    }
}
