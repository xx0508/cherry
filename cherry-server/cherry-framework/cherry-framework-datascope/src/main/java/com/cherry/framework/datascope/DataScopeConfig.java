package com.cherry.framework.datascope;

import com.cherry.framework.api.CurrentUserProvider;
import com.mybatisflex.core.FlexGlobalConfig;
import com.mybatisflex.core.dialect.DbType;
import com.mybatisflex.core.dialect.DialectFactory;
import com.mybatisflex.spring.boot.MyBatisFlexCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.autoconfigure.AutoConfiguration;

/**
 * 数据范围装配（§5.4，framework-datascope）。
 *
 * <p>经 {@link MyBatisFlexCustomizer} + {@link DialectFactory#registerDialect} 全局注册
 * {@link DataScopeDialect} 为 {@link DbType#MYSQL} 方言（替换 MySQL 默认 {@code CommonsDialectImpl}，
 * {@code DataScopeDialect.super()} 保留其全部 MySQL 行为、仅重写 {@code forSelectByQuery}，§5.4）。
 *
 * <p>customizer 在 Flex 自动配置期执行（早于首条查询）；{@code registerDialect} 为 {@code dialectMap.put}
 * 覆盖默认、即使默认已惰性计算亦被替换（§5.4）。与 framework-core 的 {@code MyBatisFlexConfig}（注册租户工厂/审计 listener）
 * 互不干扰：tenant（{@code TenantFactory}）与 datascope（{@code DataScopeDialect}）各 hook 正交叠加（§5.4）。
 */
@AutoConfiguration
public class DataScopeConfig implements MyBatisFlexCustomizer {

    private final CurrentUserProvider currentUserProvider;

    public DataScopeConfig(CurrentUserProvider currentUserProvider) {
        this.currentUserProvider = currentUserProvider;
    }

    @Bean
    DataScopeResolver dataScopeResolver() {
        return new DataScopeResolver(currentUserProvider);
    }

    @Override
    public void customize(FlexGlobalConfig globalConfig) {
        // 全局注册 DataScopeDialect 为 MYSQL 方言（替换默认，§5.4）
        DialectFactory.registerDialect(DbType.MYSQL, new DataScopeDialect(dataScopeResolver()));
    }
}
