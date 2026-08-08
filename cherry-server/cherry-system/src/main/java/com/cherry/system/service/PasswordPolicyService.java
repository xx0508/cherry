package com.cherry.system.service;

import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import com.cherry.framework.security.CherrySecurityProperties;
import com.cherry.system.domain.SysUserPassword;
import com.cherry.system.mapper.SysUserPasswordMapper;
import com.mybatisflex.core.query.QueryWrapper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static com.cherry.system.domain.table.SysUserPasswordTableDef.SYS_USER_PASSWORD;

/**
 * 密码策略服务（§6.3 安全加固）。强度校验 + 密码历史（禁最近 N 个旧哈希，存 sys_user_password，§5）+ 过期判据。
 *
 * <p>tenant 上下文：{@link SysUserPassword} 继承 {@code BaseAuditEntity} 的 {@code @Column(tenantId=true)}，
 * Flex TenantFactory 自动过滤/insert 覆写；调用方（{@link SysUserService} 的 resetPwd/changePassword）均在
 * 请求期 tenant 上下文内，历史查询/归档自动限本租户。
 *
 * <p>密码历史物理删（{@code sys_user_password} 无 {@code deleted}，旧密码过期即删，§5.2）。
 */
@Service
public class PasswordPolicyService {

    private final SysUserPasswordMapper passwordHistoryMapper;
    private final PasswordEncoder passwordEncoder;
    private final CherrySecurityProperties properties;

    public PasswordPolicyService(SysUserPasswordMapper passwordHistoryMapper, PasswordEncoder passwordEncoder,
                                 CherrySecurityProperties properties) {
        this.passwordHistoryMapper = passwordHistoryMapper;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
    }

    /**
     * 强度校验（长度/复杂度，§6.3）。违例抛 {@link BusinessException}（BAD_REQUEST + i18n 键）。
     *
     * @param rawPassword 明文密码（非空，由调用方保证）
     */
    public void validateStrength(String rawPassword) {
        CherrySecurityProperties.Password pp = properties.getPassword();
        int len = rawPassword.length();
        if (len < pp.getMinLength()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.password-too-short", pp.getMinLength());
        }
        if (len > pp.getMaxLength()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.password-too-long", pp.getMaxLength());
        }
        boolean hasLetter = false, hasDigit = false, hasSpecial = false;
        for (int i = 0; i < len; i++) {
            char c = rawPassword.charAt(i);
            if (Character.isLetter(c)) {
                hasLetter = true;
            } else if (Character.isDigit(c)) {
                hasDigit = true;
            } else {
                hasSpecial = true;
            }
        }
        if (pp.isRequireLetter() && !hasLetter
                || pp.isRequireDigit() && !hasDigit
                || pp.isRequireSpecial() && !hasSpecial) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.password-weak");
        }
    }

    /**
     * 密码历史重用检查（禁最近 N 个旧哈希，§6.3）。命中即抛 {@link BusinessException}。
     *
     * <p>查最近 N 条历史（{@code tenant_id} 经 Flex 自动过滤），逐条 {@code BCrypt.matches} 比对。
     * N&le;0 关闭（直返）。新用户无历史 -> 直返。
     *
     * @param userId      用户 id
     * @param rawPassword 待设明文密码
     */
    public void ensureNotReused(Long userId, String rawPassword) {
        int n = properties.getPassword().getHistoryCount();
        if (n <= 0) {
            return;
        }
        List<SysUserPassword> history = passwordHistoryMapper.selectListByQuery(
                QueryWrapper.create()
                        .where(SYS_USER_PASSWORD.USER_ID.eq(userId))
                        .orderBy(SYS_USER_PASSWORD.CREATE_TIME.desc())
                        .limit(n));
        for (SysUserPassword h : history) {
            if (passwordEncoder.matches(rawPassword, h.getPassword())) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "error.password-reused", n);
            }
        }
    }

    /**
     * 归档旧密码哈希到历史表 + 裁剪至 N 条（§6.3）。
     *
     * <p>归档旧哈希（非新哈希--当前密码存 sys_user.password、历史仅记旧密码供重用检查，§5.2）。
     * 超过 {@code historyCount} 的最旧记录物理删。{@code create_by}/{@code create_time} 由 AuditInsertListener 填。
     *
     * @param userId  用户 id
     * @param oldHash 旧密码 BCrypt 哈希（覆写前的 user.password）
     */
    public void archiveOldPassword(Long userId, String oldHash) {
        if (oldHash == null) {
            return;   // __system__ 无哈希场景兜底
        }
        SysUserPassword rec = new SysUserPassword();
        rec.setUserId(userId);
        rec.setPassword(oldHash);
        passwordHistoryMapper.insert(rec);
        trimHistory(userId);
    }

    /** 裁剪历史至最近 N 条（最旧者物理删，§5.2） */
    private void trimHistory(Long userId) {
        int n = properties.getPassword().getHistoryCount();
        if (n <= 0) {
            return;
        }
        List<SysUserPassword> all = passwordHistoryMapper.selectListByQuery(
                QueryWrapper.create()
                        .where(SYS_USER_PASSWORD.USER_ID.eq(userId))
                        .orderBy(SYS_USER_PASSWORD.CREATE_TIME.desc()));
        if (all.size() > n) {
            List<Long> idsToDelete = all.subList(n, all.size()).stream()
                    .map(SysUserPassword::getId)
                    .toList();
            passwordHistoryMapper.deleteBatchByIds(idsToDelete);
        }
    }

    /**
     * 是否进入过期提醒窗口（登录成功携 {@code X-Password-Expiring} 提醒头，§6.3）。
     *
     * <p>{@code now > passwordChangedAt + expireThreshold - warnThreshold} 即 true（含已过期）。
     * {@code expireThreshold}&le;0 关闭；{@code passwordChangedAt} 为 null（异常态）不提醒。
     */
    public boolean isExpiringSoon(Instant passwordChangedAt) {
        if (passwordChangedAt == null) {
            return false;
        }
        Duration threshold = properties.getPassword().getExpireThreshold();
        if (threshold == null || threshold.isZero() || threshold.isNegative()) {
            return false;
        }
        Duration warn = properties.getPassword().getExpireWarnThreshold();
        Instant expireAt = passwordChangedAt.plus(threshold);
        Instant warnAt = expireAt.minus(warn);
        return Instant.now().isAfter(warnAt);
    }
}
