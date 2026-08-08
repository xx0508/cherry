package com.cherry.framework.security.rbac;

import com.cherry.framework.api.LoginUser;
import com.cherry.framework.api.UserContext;
import com.cherry.framework.security.CherrySecurityProperties;
import com.cherry.framework.security.web.LoginUserAuthentication;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

/**
 * §11 #3 超管双闸门负向单测（§6.2）。纯 unit tier（无 Spring/DB，CI 直跑）。
 *
 * <p>超管短路须双闸门同时命中：平台租户（{@code tenantId == platformTenantId}）**且** roles 含超管键
 * （{@code superAdminRoleKey}）。平台租户门槛防提权：role_key 唯一约束为 per-tenant，仅凭 role_key 则任意
 * tenant 可自建 admin 角色提权（§6.2）。本测经 {@link SecurityContextHolder} 注入 {@link LoginUserAuthentication}
 * 驱动 {@code hasPermission}，验证双闸门各自失守即不短路、system 作用域永不短路、普通用户持权放行。
 *
 * <p>{@code isSuperAdmin} 用 {@code &&} 短路求值（租户不中即不读 role 键），故 properties 桩以 {@code lenient}
 * 预置——部分用例不会触达全部桩，严格模式会误报 UnnecessaryStubbing。
 */
class PermissionServiceTest {

    private final CherrySecurityProperties properties = mock(CherrySecurityProperties.class);
    private final PermissionService pms = new PermissionService(properties);

    @BeforeEach
    void setUp() {
        lenient().when(properties.getPlatformTenantId()).thenReturn(1L);
        lenient().when(properties.getSuperAdminRoleKey()).thenReturn("admin");
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private void authenticate(Long tenantId, Set<String> roles, Set<String> perms, boolean system) {
        UserContext uc = new UserContext(1L, tenantId, "tester", 100L, Set.of(),
                UserContext.DATA_SCOPE_ALL, roles, perms, system);
        LoginUser lu = new LoginUser(uc, "access-token", "refresh-token", Instant.now().plusSeconds(3600));
        SecurityContextHolder.getContext().setAuthentication(new LoginUserAuthentication(lu));
    }

    /** 双闸门全中 -> 超管短路 true（perms 空亦放行，§6.2）。 */
    @Test
    void superAdmin_shortCircuits_when_platformTenant_and_adminRole() {
        authenticate(1L, Set.of("admin"), Set.of(), false);
        assertThat(pms.hasPermission("system:user:delete")).isTrue();
    }

    /** 闸门 1 失守：非平台租户持 admin role_key 不放行（防 per-tenant role_key 提权，§6.2）。 */
    @Test
    void nonPlatformTenant_adminRole_doesNotEscalate() {
        authenticate(2L, Set.of("admin"), Set.of(), false);
        assertThat(pms.hasPermission("system:user:delete")).isFalse();
    }

    /** 闸门 2 失守：平台租户但非超管 role_key 不短路（perms 空则拒）。 */
    @Test
    void platformTenant_nonAdminRole_doesNotShortCircuit() {
        authenticate(1L, Set.of("common"), Set.of(), false);
        assertThat(pms.hasPermission("system:user:delete")).isFalse();
    }

    /** system 作用域永不短路（system=true -> isSuperAdmin 直接 false，走 datascope fail-closed/审计，§6.2）。 */
    @Test
    void systemScope_neverShortCircuits_evenOnPlatformWithAdminRole() {
        authenticate(1L, Set.of("admin"), Set.of(), true);
        assertThat(pms.hasPermission("system:user:delete")).isFalse();
    }

    /** 非超管但持权限码 -> 放行（短路之外的正常 perms 路径，防回归误将普通用户全拒）。 */
    @Test
    void nonSuperAdmin_withPermission_passes() {
        authenticate(1L, Set.of("common"), Set.of("system:user:delete"), false);
        assertThat(pms.hasPermission("system:user:delete")).isTrue();
    }

    /** 无认证上下文 -> false（兜底，防 NPE）。 */
    @Test
    void noAuthentication_returnsFalse() {
        // SecurityContextHolder 默认空（未 setAuthentication）
        assertThat(pms.hasPermission("system:user:delete")).isFalse();
    }
}
