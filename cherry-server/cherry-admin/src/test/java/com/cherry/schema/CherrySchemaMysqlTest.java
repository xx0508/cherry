package com.cherry.schema;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/**
 * P1 schema 验证 -- 真实 MySQL 路径（dev profile，§15）。
 *
 * <p>指向 dev profile 的 MySQL 数据源（application-dev.yml：192.168.100.109/cherry，${DB_PASSWORD:root}+env 覆盖、
 * createDatabaseIfNotExist 自动建库）。运行：
 * <pre>{@code
 * DB_PASSWORD=<你的密码> mvn -f cherry-server/cherry-admin/pom.xml test \
 *   -Dtest=CherrySchemaMysqlTest -DargLine='-Dcherry.test.realmysql=true' -Djacoco.skip=true
 * }</pre>
 * 无 {@code cherry.test.realmysql=true} 时自动 skip（不阻断常规 build）。
 *
 * <p><b>⚠ P0→P1 库重置</b>：dev 库若残留 P0 spike（spike_entity + flyway_schema_history V1__spike），
 * V1__init 同版本号冲突 -> 首次跑前 {@code DROP DATABASE cherry}（createDatabaseIfNotExist 会重建、V1__init 干净跑）。
 *
 * <p>断言继承自 {@link AbstractCherrySchemaTest}。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("dev")
@EnabledIfSystemProperty(named = "cherry.test.realmysql", matches = "true")
class CherrySchemaMysqlTest extends AbstractCherrySchemaTest {
    // 数据源由 dev profile 提供（application-dev.yml）；断言见基类。
}
