package com.cherry.config;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * §12.3 / §12.1 缺口(c) CI 测试：prod 种子密码启动检查逻辑。
 * 覆盖“种子哈希存在 -> 拒启”与“无残留 -> 放行”两条路径（纯单测，mock JdbcTemplate，无 infra）。
 */
class SeedPasswordGuardTest {

    @SuppressWarnings("unchecked")
    private static JdbcTemplate mockJdbc(Integer returns) {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(returns);
        return jdbc;
    }

    @Test
    void enforce_throws_when_seed_hash_present() {
        SeedPasswordGuard guard = new SeedPasswordGuard(mockJdbc(1));
        assertThatThrownBy(guard::enforce)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("seed admin password hash still present");
    }

    @Test
    void enforce_passes_when_no_seed_hash() {
        SeedPasswordGuard guard = new SeedPasswordGuard(mockJdbc(0));
        assertThatCode(guard::enforce).doesNotThrowAnyException();
    }

    @Test
    void enforce_passes_when_count_null_defensive() {
        SeedPasswordGuard guard = new SeedPasswordGuard(mockJdbc(null));
        assertThatCode(guard::enforce).doesNotThrowAnyException();
    }

    @Test
    void guard_is_active_under_prod_and_staging_profiles() {
        // §12.3：staging 同 prod 守种子密码（pre-prod 预验 prod 启动检查路径，防 staging 绕过）。
        Profile profile = SeedPasswordGuard.class.getAnnotation(Profile.class);
        assertThat(profile).as("@Profile 必须存在").isNotNull();
        assertThat(profile.value()).containsExactlyInAnyOrder("prod", "staging");
    }
}
