package com.cherry.framework.datascope;

import com.cherry.framework.api.UserContext;
import com.mybatisflex.core.constant.SqlConnector;
import com.mybatisflex.core.dialect.impl.CommonsDialectImpl;
import com.mybatisflex.core.query.CPI;
import com.mybatisflex.core.query.QueryCondition;
import com.mybatisflex.core.query.QueryTable;
import com.mybatisflex.core.query.QueryWrapper;

import java.util.List;

/**
 * 数据范围方言（§5.4 方式1，framework-datascope）。
 *
 * <p>{@code extends CommonsDialectImpl}：MySQL 默认方言即 {@code CommonsDialectImpl}（无单独 MysqlDialect 类，
 * no-arg 构造置 {@code KeywordWrap.BACK_QUOTE}+{@code LimitOffsetProcessor.MYSQL}），故 {@code super()} 保留
 * MySQL 全部行为（反引号包裹/LIMIT 语法/forInsertEntity…），仅重写 {@link #forSelectByQuery}。
 *
 * <p>{@link #forSelectByQuery} 仅对<b>单表 SELECT</b>（{@code CPI.getQueryTables} size==1、无 JOIN/子查询/UNION）
 * 且非 {@link DataScopeTables#EXCLUDED} 的表注入数据范围条件：
 * <ul>
 *   <li>多表 JOIN/子查询/UNION -> 不注入（不支持自动注入，数据权限走业务代码手写，§5.4）。</li>
 *   <li>排除表 -> 原样放行（dept 无关系统表）。</li>
 *   <li>单表非排除 + null {@link UserContext} -> fail-closed 抛 {@link DataScopeContextRequiredException}（§5.4/§16）。</li>
 *   <li>ALL/system -> 短路（不注条件）。</li>
 *   <li>SELF(5) -> {@code create_by = userId}；dept 维度(2/3/4) -> {@code dept_id IN (deptIdSet)}（经参数化 ? 绑定）。</li>
 * </ul>
 *
 * <p>条件经 {@link CPI#addWhereQueryCondition(QueryWrapper, QueryCondition, SqlConnector)} 结构化追加（{@code AND}），
 * 非字符串拼接；与 Flex 内置 tenant 过滤（{@code TenantFactory}）正交叠加于同一 WHERE：
 * {@code WHERE tenant_id=? AND deleted=0 AND dept_id IN(...)}（§5.4）。update/delete 不经此钩子（写侧查后改，§5.4）。
 *
 * <p>⚠ {@code CPI}（{@code com.mybatisflex.core.query.CPI}）属 Flex internal package、非稳定 API，跨 Flex 版本有变更风险；
 * Flex 升级时须复核（§5.4/§14）。
 */
public class DataScopeDialect extends CommonsDialectImpl {

    private final DataScopeResolver resolver;

    public DataScopeDialect(DataScopeResolver resolver) {
        super();   // BACK_QUOTE + MYSQL processor（MySQL 默认，保留全部 MySQL 行为）
        this.resolver = resolver;
    }

    @Override
    public String forSelectByQuery(QueryWrapper queryWrapper) {
        // 仅单表 SELECT 自动注入（多表/子查询/UNION 走业务代码，§5.4）
        List<QueryTable> tables = CPI.getQueryTables(queryWrapper);
        if (!isSingleTableSelect(queryWrapper, tables)) {
            return super.forSelectByQuery(queryWrapper);
        }
        QueryTable table = tables.get(0);
        // 排除表原样放行（dept 无关系统表，§5.4）
        if (table == null || DataScopeTables.EXCLUDED.contains(table.getName())) {
            return super.forSelectByQuery(queryWrapper);
        }

        // 单表非排除表：取上下文（null fail-closed，§5.4/§16）
        UserContext uc = resolver.requireContext();
        // ALL/system 短路（含 auth-lookup 作用域 dataScope=ALL、runAsSystem systemScope，§5.4/§16）
        if (uc.system() || uc.dataScope() == null || uc.dataScope() == UserContext.DATA_SCOPE_ALL) {
            return super.forSelectByQuery(queryWrapper);
        }

        QueryCondition cond = resolver.resolveCondition(uc, table);
        if (cond != null) {
            CPI.addWhereQueryCondition(queryWrapper, cond, SqlConnector.AND);
        }
        return super.forSelectByQuery(queryWrapper);
    }

    /** 单表 SELECT 判定：1 张表 + 无 JOIN/子查询/UNION（多表逐表注入不保证正确，§5.4） */
    private boolean isSingleTableSelect(QueryWrapper qw, List<QueryTable> tables) {
        if (tables == null || tables.size() != 1) {
            return false;
        }
        List<?> joins = CPI.getJoins(qw);
        if (joins != null && !joins.isEmpty()) {
            return false;
        }
        List<?> childSelects = CPI.getChildSelect(qw);
        if (childSelects != null && !childSelects.isEmpty()) {
            return false;
        }
        List<?> unions = CPI.getUnions(qw);
        return unions == null || unions.isEmpty();
    }
}
