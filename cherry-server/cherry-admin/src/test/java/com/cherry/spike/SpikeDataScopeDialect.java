package com.cherry.spike;

import com.mybatisflex.core.dialect.OperateType;
import com.mybatisflex.core.dialect.impl.CommonsDialectImpl;
import com.mybatisflex.core.query.QueryWrapper;

/**
 * P0 一次性 spike 数据范围 dialect（§14，P4 由正式 DataScopeDialect 替换）。
 *
 * <p>覆写 {@code prepareAuth(QueryWrapper, OperateType)} -- Flex 数据权限注入钩子。
 * 经反编译核实（mybatis-flex-core 1.11.8）：{@code selectListByQuery(QueryWrapper)} 走
 * {@code EntitySqlProvider -> IDialect.forSelectByQuery(QueryWrapper)}，而 forSelectByQuery 在
 * 偏移 5 调 {@code prepareAuth(QueryWrapper, OperateType)}（IDialect 默认 no-op）。
 *
 * <p>⚠ CommonsDialectImpl（MySQL 实际 dialect）从不调用
 * {@code prepareAuth(TableInfo, StringBuilder, OperateType)} -- 该重载仅由 forSelectOneEntityById /
 * forSelectEntityListByIds / forUpdateEntity / forDeleteEntityById 等 by-entity 路径触发。
 * 旧版 spike 误覆写 TableInfo 重载，故 dept 过滤从未注入（实测命中 2 行而非 1 行即此症）。
 * QueryWrapper 路径须覆写本重载（#1），往 QueryWrapper 追加条件，与 Flex 内置 tenant 过滤叠加于同一 WHERE。
 *
 * <p>仅对 SELECT 追加 {@code dept_id IN (1, 2)}（演示单表简单 SELECT 自动注入，§3.3/§14）。
 * CommonsDialectImpl no-arg 已配 BACK_QUOTE + MYSQL limit = 完整 MySQL dialect。
 */
public class SpikeDataScopeDialect extends CommonsDialectImpl {

    @Override
    public void prepareAuth(QueryWrapper queryWrapper, OperateType type) {
        if (type == OperateType.SELECT) {
            queryWrapper.and("dept_id IN (1, 2)");
        }
    }
}
