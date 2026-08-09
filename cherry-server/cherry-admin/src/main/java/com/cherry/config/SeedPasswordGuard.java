package com.cherry.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * §12.3 prod/staging 种子密码启动检查：profile=prod 或 staging 时若 {@code sys_user} 仍存 {@code V1__init} 种子默认密码哈希
 * （admin/admin123 的 BCrypt，逐字节比对，<b>非</b>弱口令检测--BCrypt 随机盐，改回 admin123 也不会命中同一哈希，
 * 仅捕获“从未改过种子”）即<b>拒启</b>，强制首次改密后方可运行。staging 同守（pre-prod 预验 prod 启动检查路径）。
 *
 * <p>BCrypt 哈希非密钥（§10.2 口径，[[cherry-scaffold-design]]），常量入码无碍；种子哈希来源 {@code V1__init.sql}
 * （id=2 admin）。改种子哈希须同步本常量。运行于上下文就绪后（flyway 已迁移 sys_user，查询安全）。
 * 拒启：抛 {@link IllegalStateException} 致上下文关闭、进程非零退出（docker-compose restart 策略下持续失败直至改密）。
 *
 * <p>raw JDBC 跨租户查（绕过 Flex tenant 过滤）：种子哈希任何用户残留均视为“未改种子”，全局口径。
 */
@Component
@Profile({"prod", "staging"})
public class SeedPasswordGuard implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SeedPasswordGuard.class);

    /** V1__init.sql 种子 admin/admin123 BCrypt（cost=10，60 字符）；改种子须同步。 */
    static final String SEED_ADMIN_PASSWORD_HASH =
            "$2a$10$WCGYfg6Be7IC4m5hDJqzhe3KKrZDlvOMZ25E1GJ9H84bITlfiWimu";

    private final JdbcTemplate jdbc;

    public SeedPasswordGuard(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        enforce();
    }

    /** 查 sys_user 是否仍存种子哈希；存则抛错拒启（包可见供单测直接调用）。 */
    void enforce() {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE password = ? AND deleted = 0",
                Integer.class, SEED_ADMIN_PASSWORD_HASH);
        if (count != null && count > 0) {
            log.error("prod/staging 启动检查失败：sys_user 仍存在种子默认密码哈希（admin/admin123 未改，§12.3）。"
                    + "首次部署前必须改密（见 runbook），改后重启。");
            throw new IllegalStateException(
                    "Refusing to start in prod/staging: seed admin password hash still present (§12.3). "
                    + "Change the default admin password before first prod/staging deploy.");
        }
        log.info("prod/staging 种子密码启动检查通过：无种子默认哈希残留。");
    }
}
