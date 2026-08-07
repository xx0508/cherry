package com.cherry.system.service;

import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import com.cherry.framework.api.CurrentUserProvider;
import com.cherry.framework.api.UserContext;
import com.cherry.framework.api.UserSessionPort;
import com.cherry.framework.security.CherrySecurityProperties;
import com.cherry.system.domain.SysRole;
import com.cherry.system.domain.SysRoleDept;
import com.cherry.system.domain.SysRoleMenu;
import com.cherry.system.domain.SysUserRole;
import com.cherry.system.domain.vo.SysRoleDetailVo;
import com.cherry.system.domain.vo.SysRoleVo;
import com.cherry.system.mapper.SysRoleDeptMapper;
import com.cherry.system.mapper.SysRoleMapper;
import com.cherry.system.mapper.SysRoleMenuMapper;
import com.cherry.system.mapper.SysUserRoleMapper;
import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryColumn;
import com.mybatisflex.core.query.QueryWrapper;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import static com.cherry.system.domain.table.SysRoleDeptTableDef.SYS_ROLE_DEPT;
import static com.cherry.system.domain.table.SysRoleMenuTableDef.SYS_ROLE_MENU;
import static com.cherry.system.domain.table.SysRoleTableDef.SYS_ROLE;
import static com.cherry.system.domain.table.SysUserRoleTableDef.SYS_USER_ROLE;

/**
 * 角色服务（§5.4/§6.2）。角色按租户隔离（{@code sys_role/sys_user_role/sys_role_menu/sys_role_dept}），
 * caller 须在 tenant 上下文内（登录经 {@code runAsTenant}、请求期经 {@code SecurityTenantProvider} 回退
 * LoginUser.tenantId，§3.3）。Flex TenantFactory 自动过滤 tenant_id。
 *
 * <p>P3「查后改」（§13 P3/P4 序列澄清）：点操作 update/delete 经 {@link #loadById} 前置载入
 * （{@code selectOneByQuery(WHERE id)}，越权/不存在->null->404）再 {@code update/delete WHERE id}。
 *
 * <p>**超管 role_key 全局保留（纵深防御，§6.2）**：{@link #guardRoleKey} 拒绝非平台租户创建/改名命中超管键的角色
 * （业务错误 422，避「同名不同义」混淆；超管判定须平台租户门槛、非平台 tenant 自建 admin 键不获超管权限，
 * 但仍禁用以免误配）。{@link #guardNotSuperAdminRole} 拒绝删除/停用平台超管角色本身。
 *
 * <p>**角色变更扇出踢人（§5.4/§6.3）**：角色菜单分配 / 数据范围 / 状态 / 删除 变更 -> 枚举 {@code sys_user_role}
 * 受影响 userId 经 {@link UserSessionPort#kickUser} 逐个踢（会话内不实时刷新、强制重登生效；唯一 kick 入口，§4.2）。
 * {@code UserSessionPort} 经 {@code @Lazy} 注入：破 TokenService(constructor -> LoginUserLoadPort) ↔
 * SysUserService(implements LoginUserLoadPort -> UserSessionPort) 构造期循环依赖（§3.3 回桥）。
 */
@Service
public class SysRoleService {

    /** sys_role 可排序字段白名单（§8） */
    public static final java.util.Set<String> SORTABLE_COLUMNS =
            java.util.Set.of("role_sort", "role_key", "create_time");

    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleMenuMapper roleMenuMapper;
    private final SysRoleDeptMapper roleDeptMapper;
    private final CherrySecurityProperties properties;
    private final CurrentUserProvider currentUserProvider;
    private final UserSessionPort userSessionPort;

    public SysRoleService(SysRoleMapper roleMapper, SysUserRoleMapper userRoleMapper,
                          SysRoleMenuMapper roleMenuMapper, SysRoleDeptMapper roleDeptMapper,
                          CherrySecurityProperties properties, CurrentUserProvider currentUserProvider,
                          @Lazy UserSessionPort userSessionPort) {
        this.roleMapper = roleMapper;
        this.userRoleMapper = userRoleMapper;
        this.roleMenuMapper = roleMenuMapper;
        this.roleDeptMapper = roleDeptMapper;
        this.properties = properties;
        this.currentUserProvider = currentUserProvider;
        this.userSessionPort = userSessionPort;
    }

    // ---------------- 登录载入（§6.2） ----------------

    /**
     * 查用户启用的角色（经 sys_user_role 关联，Flex 自动过滤 tenant_id，§5.4）。
     * 过滤 status=1（停用角色不授予权限/数据范围）。
     */
    public List<SysRole> selectRolesByUserId(Long userId) {
        if (userId == null) {
            return Collections.emptyList();
        }
        List<SysUserRole> userRoles = userRoleMapper.selectListByQuery(
                QueryWrapper.create().where(SYS_USER_ROLE.USER_ID.eq(userId)));
        if (userRoles.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Long> roleIds = userRoles.stream()
                .map(SysUserRole::getRoleId)
                .collect(Collectors.toSet());
        return roleMapper.selectListByIds(roleIds).stream()
                .filter(r -> r.getStatus() == null || r.getStatus() == 0)
                .toList();
    }

    /** 用户角色 role_key 集（供超管判定/UserContext.roles，§6.2）。 */
    public Set<String> selectRoleKeysByUserId(Long userId) {
        return selectRolesByUserId(userId).stream()
                .map(SysRole::getRoleKey)
                .filter(k -> k != null && !k.isBlank())
                .collect(Collectors.toSet());
    }

    // ---------------- CRUD（§8 system:role:*） ----------------

    /** 分页列表（§8 PageQuery；排序字段白名单校验、非法抛 400 不降级，§8） */
    public Page<SysRole> selectPage(com.cherry.common.core.PageQuery pq, String roleName, String roleKey, Integer status) {
        QueryWrapper qw = QueryWrapper.create();
        if (roleName != null && !roleName.isBlank()) {
            qw.and(SYS_ROLE.ROLE_NAME.like(roleName));
        }
        if (roleKey != null && !roleKey.isBlank()) {
            qw.and(SYS_ROLE.ROLE_KEY.like(roleKey));
        }
        if (status != null) {
            qw.and(SYS_ROLE.STATUS.eq(status));
        }
        QueryColumn sortCol = resolveSortColumn(pq);
        if (sortCol != null) {
            qw.orderBy(pq.isDesc() ? sortCol.desc() : sortCol.asc());
        } else if (pq.hasOrderBy()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.illegal-sort-field", pq.getOrderByColumn());
        } else {
            qw.orderBy(SYS_ROLE.ROLE_SORT.asc());
        }
        return roleMapper.paginate(new Page<>(pq.pageNum(), pq.pageSize()), qw);
    }

    /** 查后改载入（§5.4：selectOneByQuery WHERE id；越权/不存在->null） */
    public SysRole loadById(Long roleId) {
        if (roleId == null) {
            return null;
        }
        return roleMapper.selectOneByQuery(QueryWrapper.create().where(SYS_ROLE.ID.eq(roleId)));
    }

    /** 详情（角色表单初始化：角色 + 已授权 menuIds + dataScope 自定义 deptIds，§8） */
    public SysRoleDetailVo selectDetail(Long roleId) {
        SysRole role = loadById(roleId);
        if (role == null) {
            return null;
        }
        List<Long> menuIds = roleMenuMapper.selectListByQuery(
                        QueryWrapper.create().where(SYS_ROLE_MENU.ROLE_ID.eq(roleId)))
                .stream().map(SysRoleMenu::getMenuId).toList();
        List<Long> deptIds = roleDeptMapper.selectListByQuery(
                        QueryWrapper.create().where(SYS_ROLE_DEPT.ROLE_ID.eq(roleId)))
                .stream().map(SysRoleDept::getDeptId).toList();
        return new SysRoleDetailVo(SysRoleVo.from(role), menuIds, deptIds);
    }

    /**
     * 当前租户上下文下全量角色（非分页、按 role_sort 升序；Flex 自动过滤 tenant_id，§5.4）。
     *
     * <p>供用户-角色分配对话框枚举可选角色（caller 须在目标租户上下文内：
     * 普通请求期已就绪；超管跨租户编辑须经 {@code runAsTenant(user.tenantId)} 包裹，§3.3）。
     * 含停用角色（{@code status=1}）--对话框据 status 标记不可选、已分配的停用角色回显 checked+disabled。
     */
    public List<SysRole> selectListAll() {
        return roleMapper.selectListByQuery(
                QueryWrapper.create().orderBy(SYS_ROLE.ROLE_SORT.asc()));
    }

    /** 新增（tenant_id 由 Flex TenantFactory 自动填；role_key 超管键守卫，§6.2） */
    public Long insert(SysRole role) {
        guardRoleKey(role.getRoleKey(), currentTenantId());
        if (role.getStatus() == null) role.setStatus(0);
        if (role.getDataScope() == null) role.setDataScope(1);
        if (role.getMenuCheckStrictly() == null) role.setMenuCheckStrictly(1);
        if (role.getDeptCheckStrictly() == null) role.setDeptCheckStrictly(1);
        roleMapper.insert(role);
        return role.getId();
    }

    /**
     * 更新（查后改，§5.4）：载入（404 if null）-> role_key 守卫 -> 应用可变字段 -> {@code update WHERE id + version}（409 if 0）。
     * 仅 profile 字段（status 经 changeStatus、dataScope 经 dataScope 子操作，§8）。
     */
    public void update(Long id, String roleName, String roleKey, Integer roleSort,
                       Integer menuCheckStrictly, Integer deptCheckStrictly) {
        SysRole role = loadById(id);
        if (role == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.role");
        }
        if (roleKey != null && !roleKey.equals(role.getRoleKey())) {
            // 改名命中超管键：仅平台租户角色允许（且禁止把平台超管角色的键改掉、致超管判定失效，§6.2）
            if (isSuperAdminRole(role)) {
                throw new BusinessException(ResultCode.BUSINESS_VIOLATION, "error.super-admin-role-key-readonly");
            }
            guardRoleKey(roleKey, role.getTenantId());
            role.setRoleKey(roleKey);
        }
        if (roleName != null) role.setRoleName(roleName);
        if (roleSort != null) role.setRoleSort(roleSort);
        if (menuCheckStrictly != null) role.setMenuCheckStrictly(menuCheckStrictly);
        if (deptCheckStrictly != null) role.setDeptCheckStrictly(deptCheckStrictly);
        if (roleMapper.update(role) == 0) {
            throw new BusinessException(ResultCode.OPTIMISTIC_LOCK_CONFLICT, "error.optimistic-lock");
        }
    }

    /**
     * 删除（查后改，§5.4）：逐个载入（404 if null）-> 超管角色禁删（§6.2）-> 扇出踢受影响用户 -> {@code deleteById}。
     */
    public void delete(List<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return;
        }
        for (Long roleId : roleIds) {
            SysRole role = loadById(roleId);
            if (role == null) {
                throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity.id", "entity.role", roleId);
            }
            guardNotSuperAdminRole(role);
            kickUsersOfRole(roleId);
            roleMapper.deleteById(roleId);
        }
    }

    /** 改状态（查后改 + 扇出踢人：停用角色 -> 受影响用户 perms/dataScope 失效须重登，§5.4） */
    public void changeStatus(Long roleId, Integer status) {
        SysRole role = loadById(roleId);
        if (role == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.role");
        }
        guardNotSuperAdminRole(role);
        role.setStatus(status);
        if (roleMapper.update(role) == 0) {
            throw new BusinessException(ResultCode.OPTIMISTIC_LOCK_CONFLICT, "error.optimistic-lock");
        }
        kickUsersOfRole(roleId);
    }

    /**
     * 数据范围（§5.4）：设 {@code sys_role.data_scope} + 替换 {@code sys_role_dept}（仅 data_scope=2 自定义部门集）
     * + 扇出踢受影响用户（dataScope 登录载入、会话内不刷新，§5.4）。
     */
    public void updateDataScope(Long roleId, Integer dataScope, List<Long> deptIds) {
        if (dataScope == null || dataScope < 1 || dataScope > 5) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.illegal-data-scope");
        }
        SysRole role = loadById(roleId);
        if (role == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.role");
        }
        guardNotSuperAdminRole(role);
        role.setDataScope(dataScope);
        if (roleMapper.update(role) == 0) {
            throw new BusinessException(ResultCode.OPTIMISTIC_LOCK_CONFLICT, "error.optimistic-lock");
        }
        // 替换 sys_role_dept（仅 data_scope=2 存自定义部门集，其余清空，§5.4）
        roleDeptMapper.deleteByQuery(QueryWrapper.create().where(SYS_ROLE_DEPT.ROLE_ID.eq(roleId)));
        if (dataScope == 2 && deptIds != null) {
            for (Long deptId : deptIds) {
                SysRoleDept rd = new SysRoleDept();
                rd.setRoleId(roleId);
                rd.setDeptId(deptId);
                rd.setTenantId(role.getTenantId());   // 显式置、超管跨租户编辑亦正确（§3.3）
                roleDeptMapper.insert(rd);
            }
        }
        kickUsersOfRole(roleId);
    }

    /**
     * 角色-菜单分配（§13 P3 角色-菜单）：替换 {@code sys_role_menu} + 扇出踢受影响用户
     * （perms 登录载入、会话内不刷新，§5.4/§6.3）。
     */
    public void updateRoleMenu(Long roleId, List<Long> menuIds) {
        SysRole role = loadById(roleId);
        if (role == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.role");
        }
        roleMenuMapper.deleteByQuery(QueryWrapper.create().where(SYS_ROLE_MENU.ROLE_ID.eq(roleId)));
        if (menuIds != null) {
            for (Long menuId : menuIds) {
                SysRoleMenu rm = new SysRoleMenu();
                rm.setRoleId(roleId);
                rm.setMenuId(menuId);
                rm.setTenantId(role.getTenantId());   // 显式置、超管跨租户编辑亦正确（§3.3）
                roleMenuMapper.insert(rm);
            }
        }
        kickUsersOfRole(roleId);
    }

    // ---------------- internals ----------------

    /** 角色变更扇出：枚举 sys_user_role 受影响 userId 逐个踢（§5.4/§4.2 唯一 kick 入口） */
    private void kickUsersOfRole(Long roleId) {
        List<SysUserRole> userRoles = userRoleMapper.selectListByQuery(
                QueryWrapper.create().where(SYS_USER_ROLE.ROLE_ID.eq(roleId)));
        for (SysUserRole ur : userRoles) {
            userSessionPort.kickUser(ur.getUserId());
        }
    }

    /** 超管键守卫（§6.2）：非平台租户不得使用命中超管键的 role_key（业务错误，纵深防御） */
    private void guardRoleKey(String roleKey, Long tenantId) {
        if (roleKey != null && roleKey.equals(properties.getSuperAdminRoleKey())
                && (tenantId == null || !tenantId.equals(properties.getPlatformTenantId()))) {
            throw new BusinessException(ResultCode.BUSINESS_VIOLATION, "error.super-admin-role-key-forbidden", roleKey);
        }
    }

    /** 超管角色禁删/禁停用（§6.2）：平台租户 + 超管键的角色本身受保护 */
    private void guardNotSuperAdminRole(SysRole role) {
        if (isSuperAdminRole(role)) {
            throw new BusinessException(ResultCode.BUSINESS_VIOLATION, "error.super-admin-role-protected");
        }
    }

    /** 是否平台超管角色（§6.2 双门槛：tenantId==平台租户 且 role_key==超管键） */
    private boolean isSuperAdminRole(SysRole role) {
        return role != null
                && role.getTenantId() != null
                && role.getTenantId().equals(properties.getPlatformTenantId())
                && properties.getSuperAdminRoleKey().equals(role.getRoleKey());
    }

    private Long currentTenantId() {
        UserContext uc = currentUserProvider.current();
        return uc == null ? null : uc.tenantId();
    }

    /** 排序字段白名单 -> QueryColumn（§8：非裸字符串拼、经白名单映射） */
    private QueryColumn resolveSortColumn(com.cherry.common.core.PageQuery pq) {
        if (!pq.hasOrderBy()) {
            return null;
        }
        return switch (pq.getOrderByColumn().trim().toLowerCase(Locale.ROOT)) {
            case "role_sort" -> SYS_ROLE.ROLE_SORT;
            case "role_key" -> SYS_ROLE.ROLE_KEY;
            case "create_time" -> SYS_ROLE.CREATE_TIME;
            default -> null;
        };
    }
}
