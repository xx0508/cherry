package com.cherry.system;

import com.cherry.common.exception.BusinessException;
import com.cherry.framework.security.CherrySecurityProperties;
import com.cherry.system.mapper.SysUserPasswordMapper;
import com.cherry.system.service.PasswordPolicyService;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/**
 * 密码策略单测（§6.3 安全加固）。纯逻辑、无 Spring/DB：
 * <ul>
 *   <li>强度校验：过短/过长/缺字母/缺数字 -> 抛 {@link BusinessException}；合规 -> 过。</li>
 *   <li>过期判据（{@code isExpiringSoon}）：临近过期/已过期 -> true；近期改过/null/关闭 -> false。</li>
 * </ul>
 * 历史重用/归档（{@code ensureNotReused}/{@code archiveOldPassword}）涉 DB，见 realmysql flow 测试。
 */
class PasswordPolicyServiceTest {

    private static PasswordPolicyService service(CherrySecurityProperties.Password pp) {
        CherrySecurityProperties props = new CherrySecurityProperties();
        props.setPassword(pp);
        return new PasswordPolicyService(mock(SysUserPasswordMapper.class),
                new BCryptPasswordEncoder(), props);
    }

    /** 默认策略：min8/max64/requireLetter+requireDigit/history5/expire90d/warn7d */
    private static CherrySecurityProperties.Password password() {
        return new CherrySecurityProperties.Password();
    }

    // ---------------- 强度校验 ----------------

    @Test
    void validateStrength_tooShort_throws() {
        assertThatThrownBy(() -> service(password()).validateStrength("Ab1"))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void validateStrength_tooLong_throws() {
        CherrySecurityProperties.Password pp = password();
        pp.setMaxLength(5);
        // 11 字符：过 min(8) 但超 max(5) -> 抛
        assertThatThrownBy(() -> service(pp).validateStrength("Abcdefghij1"))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void validateStrength_missingDigit_throws() {
        assertThatThrownBy(() -> service(password()).validateStrength("abcdefgh"))
                .isInstanceOf(BusinessException.class);   // 字母无数字
    }

    @Test
    void validateStrength_missingLetter_throws() {
        assertThatThrownBy(() -> service(password()).validateStrength("12345678"))
                .isInstanceOf(BusinessException.class);   // 数字无字母
    }

    @Test
    void validateStrength_valid_passes() {
        assertThatCode(() -> service(password()).validateStrength("Abcdef12"))
                .doesNotThrowAnyException();
    }

    @Test
    void validateStrength_specialOnly_whenNotRequired_passes() {
        // 默认 requireSpecial=false；含字母+数字即过（特殊字符无关）
        assertThatCode(() -> service(password()).validateStrength("Abcd1234!"))
                .doesNotThrowAnyException();
    }

    // ---------------- 过期判据 ----------------

    @Test
    void isExpiringSoon_recentPassword_false() {
        // expire=90d/warn=7d -> 提醒窗口始于改密后 83d；10d 远未到
        Instant recent = Instant.now().minus(10, ChronoUnit.DAYS);
        assertThat(service(password()).isExpiringSoon(recent)).isFalse();
    }

    @Test
    void isExpiringSoon_nearExpiry_true() {
        // 85d > 83d 窗口 -> true
        Instant old = Instant.now().minus(85, ChronoUnit.DAYS);
        assertThat(service(password()).isExpiringSoon(old)).isTrue();
    }

    @Test
    void isExpiringSoon_null_false() {
        assertThat(service(password()).isExpiringSoon(null)).isFalse();
    }

    @Test
    void isExpiringSoon_disabled_false() {
        CherrySecurityProperties.Password pp = password();
        pp.setExpireThreshold(Duration.ZERO);   // 关闭过期检查
        Instant veryOld = Instant.now().minus(365, ChronoUnit.DAYS);
        assertThat(service(pp).isExpiringSoon(veryOld)).isFalse();
    }
}
