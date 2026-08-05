package com.cherry.framework.security.session;

import com.cherry.framework.api.LoginUserLoadPort;
import com.cherry.framework.api.UserContext;
import com.cherry.framework.security.CherrySecurityProperties;

import java.util.Set;

/**
 * {@link LoginUserLoadPort} P2a 占位实现（§3.3/§4.2 miss 重建兜底）。
 *
 * <p>固定回填平台超管 UserContext，使 token 校验/刷新链路在 P3 真实用户/角色装配落位前可独立走通。
 * 由 {@link CherrySecurityStubConfiguration} 以 {@code @Bean @ConditionalOnMissingBean(LoginUserLoadPort.class)}
 * 装配：P3 cherry-system 提供真实 {@code loadByUserId}（join sys_user_role/sys_role）时本 bean 自动退场，无需改 TokenService。
 *
 * <p>不在此处用 {@code @Component + @ConditionalOnMissingBean}：组件扫描期的条件求值不可靠
 * （Boot 仅保证 {@code @ConditionalOnMissingBean} 在 {@code @Configuration}/@Bean 上生效）。
 */
public class StubLoginUserLoadPort implements LoginUserLoadPort {

    private final CherrySecurityProperties properties;

    public StubLoginUserLoadPort(CherrySecurityProperties properties) {
        this.properties = properties;
    }

    @Override
    public UserContext loadByUserId(Long userId) {
        // P2b stub：admin(2)=平台超管 / user(3)=普通用户(perms={test:perm}，验 @pms 放行/拒绝)。P3 真实 join 替换。
        if (userId != null && userId == 3L) {
            return new UserContext(
                    userId,
                    properties.getPlatformTenantId(),
                    "user",
                    null,
                    Set.of(),
                    UserContext.DATA_SCOPE_ALL,
                    Set.of("user"),
                    Set.of("test:perm"),
                    false
            );
        }
        // P2a 占位：其余 userId 一律回填平台超管（仅 admin 账号可用，§5.3 种子）
        return new UserContext(
                userId,
                properties.getPlatformTenantId(),
                "admin",
                null,
                Set.of(),
                UserContext.DATA_SCOPE_ALL,
                Set.of(properties.getSuperAdminRoleKey()),
                Set.of(),
                false
        );
    }
}
