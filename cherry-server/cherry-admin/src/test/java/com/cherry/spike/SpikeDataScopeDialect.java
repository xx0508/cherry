package com.cherry.spike;

import com.mybatisflex.core.dialect.OperateType;
import com.mybatisflex.core.dialect.impl.CommonsDialectImpl;
import com.mybatisflex.core.table.TableInfo;

/**
 * P0 一次性 spike 数据范围 dialect（§14，P4 由正式 DataScopeDialect 替换）。
 *
 * <p>覆写 {@code prepareAuth(TableInfo, StringBuilder, OperateType)} —— Flex 官方数据权限注入钩子，
 * 在 buildSelectSql 中于 buildTenantCondition（追加 tenant_id）之后调用，故 dept_id 与 tenant_id 同 WHERE 叠加。
 * 仅对 spike_entity 的 SELECT 追加 {@code AND dept_id IN (1, 2)}（演示单表简单 SELECT 自动注入，§3.3）。
 * CommonsDialectImpl no-arg 已配 BACK_QUOTE + MYSQL limit = 完整 MySQL dialect。
 */
public class SpikeDataScopeDialect extends CommonsDialectImpl {

    @Override
    public void prepareAuth(TableInfo tableInfo, StringBuilder sql, OperateType type) {
        if (type == OperateType.SELECT && "spike_entity".equals(tableInfo.getTableName())) {
            sql.append(" AND dept_id IN (1, 2)");
        }
    }
}
