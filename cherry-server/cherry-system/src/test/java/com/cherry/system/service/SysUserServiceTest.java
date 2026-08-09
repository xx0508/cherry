package com.cherry.system.service;

import com.cherry.framework.api.UserContext;
import com.cherry.framework.security.CherrySecurityProperties;
import com.cherry.system.domain.SysRole;
import com.cherry.system.domain.SysRoleDept;
import com.cherry.system.domain.SysUser;
import com.cherry.system.mapper.SysRoleDeptMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * {@link SysUserService#buildUserContext} 多角色/多租户单测（§5.4/§6.2/§11）。
 *
 * <p>补 alignment.md §11 ⚠️ 缺口：{@code DataScopeResolverTest} 仅单角色消费预计算 UserContext，
 * 多角色合并在本方法（dataScope 取最宽 {@code min}、deptIdSet 跨维 union、ALL/SELF 不贡献 dept、
 * 无角色 fail-closed SELF、超管双门槛跨租户防提权）。纯 Mockito、无 Spring/DB。
 *
 * <p>data_scope 语义：1=ALL（最宽，短路 dept 注入）2=CUSTOM 3=DEPT 4=DEPT_AND_CHILD 5=SELF（最窄）；
 * 数值越小越宽，{@code min} 即取最宽口径（§5.4/§6.2）。
 */
@ExtendWith(MockitoExtension.class)
class SysUserServiceTest {

    private static final long PLATFORM_TENANT = 1L;
    private static final String SUPER_ADMIN_KEY = "admin";

    @Mock private SysRoleService roleService;
    @Mock private SysMenuService menuService;
    @Mock private SysDeptService deptService;
    @Mock private SysRoleDeptMapper roleDeptMapper;
    @Mock private CherrySecurityProperties properties;

    private SysUserService service;

    @BeforeEach
    void setUp() {
        // buildUserContext 仅用 roleService/menuService/deptService/roleDeptMapper/properties；
        // 其余构造器依赖（userMapper/userRoleMapper/passwordEncoder/userSessionPort/passwordPolicyService）
        // 本测试不触及，传 null。
        service = new SysUserService(
                null, roleService, menuService, deptService, roleDeptMapper, null,
                properties, null, null, null);
    }

    // ---------------- 多角色：dataScope 取最宽（min） ----------------

    @Test
    void multi_role_min_datascope_takes_widest() {
        // ds=3（本部门，较宽）+ ds=4（本部门及以下，较窄）-> min=3 最宽
        SysUser user = user(7L, PLATFORM_TENANT, 100L);
        stubPlatform();
        when(roleService.selectRolesByUserId(7L)).thenReturn(List.of(role(11L, "dept", 3), role(12L, "deptChild", 4)));
        when(menuService.selectPermsByUserId(7L)).thenReturn(Set.of());
        when(deptService.resolveDeptIds(100L)).thenReturn(Set.of(100L, 200L));

        UserContext uc = service.buildUserContext(user);

        assertThat(uc.dataScope()).isEqualTo(3);   // min(3,4)=3 最宽
        // ds=3 贡献 user.deptId=100；ds=4 贡献子树 {100,200} -> union
        assertThat(uc.deptIdSet()).containsExactlyInAnyOrder(100L, 200L);
    }

    @Test
    void all_and_self_mix_yields_all_with_empty_deptset() {
        // ds=1（ALL）+ ds=5（SELF）-> min=1 ALL 最宽；ALL/SELF 不贡献 dept 维度 -> 空
        SysUser user = user(7L, PLATFORM_TENANT, 100L);
        stubPlatform();
        when(roleService.selectRolesByUserId(7L)).thenReturn(List.of(role(11L, "all", 1), role(12L, "self", 5)));
        when(menuService.selectPermsByUserId(7L)).thenReturn(Set.of());

        UserContext uc = service.buildUserContext(user);

        assertThat(uc.dataScope()).isEqualTo(UserContext.DATA_SCOPE_ALL);
        assertThat(uc.deptIdSet()).isEmpty();   // ALL/SELF 均不贡献 dept 维度
    }

    @Test
    void cross_dimension_dept_union() {
        // ds=2(CUSTOM,{300}) + ds=3(DEPT,{100}) + ds=4(DEPT_AND_CHILD,{100,200}) -> min=2，union={100,200,300}
        SysUser user = user(7L, PLATFORM_TENANT, 100L);
        stubPlatform();
        when(roleService.selectRolesByUserId(7L)).thenReturn(
                List.of(role(11L, "custom", 2), role(12L, "dept", 3), role(13L, "deptChild", 4)));
        when(menuService.selectPermsByUserId(7L)).thenReturn(Set.of());
        when(roleDeptMapper.selectListByQuery(any())).thenReturn(List.of(roleDept(300L)));
        when(deptService.resolveDeptIds(100L)).thenReturn(Set.of(100L, 200L));

        UserContext uc = service.buildUserContext(user);

        assertThat(uc.dataScope()).isEqualTo(2);   // min(2,3,4)=2 最宽
        assertThat(uc.deptIdSet()).containsExactlyInAnyOrder(100L, 200L, 300L);
    }

    // ---------------- 无角色 fail-closed（§5.4） ----------------

    @Test
    void no_role_fails_closed_to_self() {
        SysUser user = user(7L, PLATFORM_TENANT, 100L);
        stubPlatform();
        when(roleService.selectRolesByUserId(7L)).thenReturn(List.of());
        when(menuService.selectPermsByUserId(7L)).thenReturn(Set.of());

        UserContext uc = service.buildUserContext(user);

        assertThat(uc.dataScope()).isEqualTo(5);   // SELF fail-closed（端点已 @pms 挡，此为兜底）
        assertThat(uc.deptIdSet()).isEmpty();
    }

    // ---------------- 超管双门槛（§6.2 防提权） ----------------

    @Test
    void platform_super_admin_short_circuits_to_all() {
        // 平台租户 + 超管键 -> 超管短路 ALL（即使角色自身 dataScope=5）
        SysUser user = user(7L, PLATFORM_TENANT, 100L);
        stubPlatform();
        when(roleService.selectRolesByUserId(7L)).thenReturn(List.of(role(11L, SUPER_ADMIN_KEY, 5)));
        when(menuService.selectPermsByUserId(7L)).thenReturn(Set.of());

        UserContext uc = service.buildUserContext(user);

        assertThat(uc.dataScope()).isEqualTo(UserContext.DATA_SCOPE_ALL);
        assertThat(uc.deptIdSet()).isEmpty();
    }

    @Test
    void non_platform_tenant_admin_key_not_super_admin() {
        // 非平台租户 -> isSuperAdmin 在 tenantId 检查即短路 false（不读 superAdminRoleKey），走普通角色逻辑按 ds=5 落 SELF
        SysUser user = user(7L, 999L, 100L);   // 非平台租户
        when(properties.getPlatformTenantId()).thenReturn(PLATFORM_TENANT);
        when(roleService.selectRolesByUserId(7L)).thenReturn(List.of(role(11L, SUPER_ADMIN_KEY, 5)));
        when(menuService.selectPermsByUserId(7L)).thenReturn(Set.of());

        UserContext uc = service.buildUserContext(user);

        assertThat(uc.dataScope()).isEqualTo(5);   // 未提权至 ALL，按角色 ds=5 SELF
        assertThat(uc.deptIdSet()).isEmpty();
    }

    // ---------------- helpers ----------------

    private void stubPlatform() {
        when(properties.getPlatformTenantId()).thenReturn(PLATFORM_TENANT);
        when(properties.getSuperAdminRoleKey()).thenReturn(SUPER_ADMIN_KEY);
    }

    private static SysUser user(Long id, Long tenantId, Long deptId) {
        SysUser u = new SysUser();
        u.setId(id);
        u.setTenantId(tenantId);
        u.setUserName("tester");
        u.setDeptId(deptId);
        return u;
    }

    private static SysRole role(Long id, String key, int dataScope) {
        SysRole r = new SysRole();
        r.setId(id);
        r.setRoleKey(key);
        r.setDataScope(dataScope);
        return r;
    }

    private static SysRoleDept roleDept(Long deptId) {
        SysRoleDept rd = new SysRoleDept();
        rd.setDeptId(deptId);
        return rd;
    }
}
