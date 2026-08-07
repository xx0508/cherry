package com.cherry.system.service;

import com.cherry.common.core.PageQuery;
import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import com.cherry.framework.api.TenantContextHolder;
import com.cherry.framework.security.CherrySecurityProperties;
import com.cherry.system.domain.SysMenu;
import com.cherry.system.domain.SysRole;
import com.cherry.system.domain.SysTenant;
import com.cherry.system.domain.SysUser;
import com.cherry.system.mapper.SysTenantMapper;
import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryColumn;
import com.mybatisflex.core.query.QueryWrapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

import static com.cherry.system.domain.table.SysTenantTableDef.SYS_TENANT;

/**
 * 租户服务（§5.3/§6.3/§8 {@code system:tenant:*}）。{@code sys_tenant} 全局共享（无 tenant_id），
 * 登录经 {@code tenant_code} 解析（{@link #findByCode} 显式 {@code runCrossTenant} 旁路、解析期无 tenant 上下文，§6.3）；
 * CRUD 列表/详情由超管跨租户可见（{@code sys_tenant} 无 tenant 过滤，§6.2）。
 *
 * <p>**onboarding（§5.3，{@code POST /system/tenant}）**：事务内建 {@code sys_tenant} 行 + 该租户初始 admin 用户 +
 * 租户管理员角色（{@code role_key=tenant_admin} 非超管键、{@code data_scope=1} 仅本租户全数据、不跨租户）+
 * {@code role_menu}（分配全局菜单树、剔除租户管理 {@code system:tenant:*} 保隔离）。超管跨租户建租户时
 * {@code TenantFactory} 返回空数组、{@code tenant_id} 不会被自动填，**onboarding 显式置 tenant_id**（§3.3）；
 * 全局表（sys_tenant）无 tenant_id 列、不受 TenantFactory 影响。
 */
@Service
public class SysTenantService {

    /** sys_tenant 可排序字段白名单（§8） */
    public static final java.util.Set<String> SORTABLE_COLUMNS =
            java.util.Set.of("tenant_code", "create_time");

    /** 租户管理员角色键（非超管键；超管判定须平台租户门槛，§6.2） */
    private static final String TENANT_ADMIN_ROLE_KEY = "tenant_admin";
    private static final String TENANT_ADMIN_ROLE_NAME = "租户管理员";
    /** 租户管理员默认用户名（租户初始管理员） */
    private static final String TENANT_ADMIN_USERNAME = "admin";

    private final SysTenantMapper tenantMapper;
    private final SysUserService userService;
    private final SysRoleService roleService;
    private final SysMenuService menuService;
    private final CherrySecurityProperties properties;

    public SysTenantService(SysTenantMapper tenantMapper, SysUserService userService, SysRoleService roleService,
                            SysMenuService menuService, CherrySecurityProperties properties) {
        this.tenantMapper = tenantMapper;
        this.userService = userService;
        this.roleService = roleService;
        this.menuService = menuService;
        this.properties = properties;
    }

    /** 按 tenant_code 解析租户（全局表、runCrossTenant 旁路，§6.3）。未找到返 null。 */
    public SysTenant findByCode(String tenantCode) {
        if (tenantCode == null || tenantCode.isBlank()) {
            return null;
        }
        return TenantContextHolder.runCrossTenant(() ->
                tenantMapper.selectOneByQuery(QueryWrapper.create().where(SYS_TENANT.TENANT_CODE.eq(tenantCode))));
    }

    /**
     * 租户可登录校验（§6.3）：status=0 启用 **且**（expire_time 为空或未过期）。
     *
     * @param tenant 解析到的租户（可为 null）
     * @return true=可登录；false=不存在/停用/过期
     */
    public boolean isUsable(SysTenant tenant) {
        if (tenant == null) {
            return false;
        }
        if (tenant.getStatus() != null && tenant.getStatus() == 1) {
            return false;   // 停用拒登
        }
        Instant expire = tenant.getExpireTime();
        return expire == null || expire.isAfter(Instant.now());
    }

    // ---------------- CRUD（§8 system:tenant:*；超管跨租户，sys_tenant 全局表） ----------------

    /** 分页列表（§8；sys_tenant 全局表无 tenant 过滤、超管见全量；排序白名单、非法抛 400 不降级） */
    public Page<SysTenant> selectPage(PageQuery pq, String tenantCode, String tenantName, Integer status) {
        QueryWrapper qw = QueryWrapper.create();
        if (tenantCode != null && !tenantCode.isBlank()) {
            qw.and(SYS_TENANT.TENANT_CODE.like(tenantCode));
        }
        if (tenantName != null && !tenantName.isBlank()) {
            qw.and(SYS_TENANT.TENANT_NAME.like(tenantName));
        }
        if (status != null) {
            qw.and(SYS_TENANT.STATUS.eq(status));
        }
        QueryColumn sortCol = resolveSortColumn(pq);
        if (sortCol != null) {
            qw.orderBy(pq.isDesc() ? sortCol.desc() : sortCol.asc());
        } else if (pq.hasOrderBy()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.illegal-sort-field", pq.getOrderByColumn());
        } else {
            qw.orderBy(SYS_TENANT.CREATE_TIME.desc());
        }
        return tenantMapper.paginate(new Page<>(pq.pageNum(), pq.pageSize()), qw);
    }

    /** 查后改载入（§5.4：selectOneByQuery WHERE id；不存在->null->404） */
    public SysTenant loadById(Long id) {
        if (id == null) {
            return null;
        }
        return tenantMapper.selectOneByQuery(QueryWrapper.create().where(SYS_TENANT.ID.eq(id)));
    }

    /**
     * 租户 onboarding（§5.3，{@code POST /system/tenant}）：事务内建 sys_tenant + 初始 admin 用户 +
     * 租户管理员角色 + role_menu（全局菜单树、剔除租户管理）。超管上下文 TenantFactory 空数组 -> 显式置 tenant_id（§3.3）。
     *
     * @param tenant        租户（tenantCode/tenantName/contact/domain/expireTime/status 由 caller 置）
     * @param adminPassword 初始管理员密码（super-admin 显式提供；不硬编码默认，§10.2 零硬编码密钥）
     * @return 新租户 id
     */
    @Transactional
    public Long onboard(SysTenant tenant, String adminPassword) {
        if (tenant.getTenantCode() == null || tenant.getTenantCode().isBlank()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.tenant-code-required");
        }
        if (adminPassword == null || adminPassword.isBlank()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.tenant-admin-password-required");
        }
        if (findByCode(tenant.getTenantCode()) != null) {
            throw new BusinessException(ResultCode.BUSINESS_VIOLATION, "error.tenant-code-exists", tenant.getTenantCode());
        }
        if (tenant.getStatus() == null) tenant.setStatus(0);

        // (1) sys_tenant 行（全局表、无 tenant_id 列）；onboarding 事务内建租户 -> newTenantId
        tenantMapper.insert(tenant);
        Long newTenantId = tenant.getId();

        // (2) 租户管理员角色（role_key=tenant_admin 非超管键、data_scope=1 仅本租户全数据，§5.3）。
        // 超管上下文 TenantFactory 返空数组、不自动填 tenant_id -> 显式置 newTenantId（§3.3）。
        SysRole role = new SysRole();
        role.setTenantId(newTenantId);
        role.setRoleKey(TENANT_ADMIN_ROLE_KEY);
        role.setRoleName(TENANT_ADMIN_ROLE_NAME);
        role.setRoleSort(1);
        role.setDataScope(1);
        role.setStatus(0);
        roleService.insert(role);   // guardRoleKey：tenant_admin 非超管键、放行（§6.2）

        // (3) role_menu：分配全局菜单树，剔除租户管理（system:tenant:*）保多租户隔离（tenant_admin 不建/删租户）。
        List<Long> menuIds = menuService.selectList(null, 0).stream()
                .filter(m -> {
                    String perms = m.getPerms();
                    return perms == null || perms.isBlank() || !perms.startsWith("system:tenant:");
                })
                .map(SysMenu::getId)
                .toList();
        roleService.updateRoleMenu(role.getId(), menuIds);   // rm.tenantId = role.tenantId = newTenantId（显式）

        // (4) 初始 admin 用户（tenant_id 显式置、密码 BCrypt 编码、分配租户管理员角色）。
        SysUser admin = new SysUser();
        admin.setTenantId(newTenantId);
        admin.setUserName(TENANT_ADMIN_USERNAME);
        admin.setNickName(TENANT_ADMIN_ROLE_NAME);
        admin.setStatus(0);
        userService.insert(admin, adminPassword, List.of(role.getId()));   // assignRoles tenantId=newTenantId

        return newTenantId;
    }

    /** 更新租户 profile（查后改，§5.4）：载入（404 if null）-> 应用可变字段 -> update WHERE id + version（409 if 0） */
    public void update(Long id, String tenantName, Integer status, String contact, String domain, Instant expireTime) {
        SysTenant tenant = loadById(id);
        if (tenant == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.tenant");
        }
        if (tenantName != null) tenant.setTenantName(tenantName);
        if (status != null) tenant.setStatus(status);
        if (contact != null) tenant.setContact(contact);
        if (domain != null) tenant.setDomain(domain);
        if (expireTime != null) tenant.setExpireTime(expireTime);
        if (tenantMapper.update(tenant) == 0) {
            throw new BusinessException(ResultCode.OPTIMISTIC_LOCK_CONFLICT, "error.optimistic-lock");
        }
    }

    /** 删除租户（查后改，§5.4）：逐个载入（404 if null）-> 平台租户禁删（§5.3）-> 软删。per-tenant 数据清理留后（停用即拒登） */
    public void delete(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        for (Long id : ids) {
            SysTenant tenant = loadById(id);
            if (tenant == null) {
                throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity.id", "entity.tenant", id);
            }
            if (id.equals(properties.getPlatformTenantId())) {
                throw new BusinessException(ResultCode.BUSINESS_VIOLATION, "error.platform-tenant-undeletable");
            }
            tenantMapper.deleteById(id);
        }
    }

    // ---------------- internals ----------------

    private QueryColumn resolveSortColumn(PageQuery pq) {
        if (!pq.hasOrderBy()) {
            return null;
        }
        return switch (pq.getOrderByColumn().trim().toLowerCase(Locale.ROOT)) {
            case "tenant_code" -> SYS_TENANT.TENANT_CODE;
            case "create_time" -> SYS_TENANT.CREATE_TIME;
            default -> null;
        };
    }
}
