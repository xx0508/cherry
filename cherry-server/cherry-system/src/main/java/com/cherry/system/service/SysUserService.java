package com.cherry.system.service;

import com.cherry.common.constant.SecurityConstants;
import com.cherry.common.core.PageQuery;
import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import com.cherry.framework.api.LoginUserLoadPort;
import com.cherry.framework.api.TenantContextHolder;
import com.cherry.framework.api.UserContext;
import com.cherry.framework.api.UserContextHolder;
import com.cherry.framework.api.UserSessionPort;
import com.cherry.framework.security.CherrySecurityProperties;
import com.cherry.system.domain.SysRole;
import com.cherry.system.domain.SysRoleDept;
import com.cherry.system.domain.SysUser;
import com.cherry.system.domain.SysUserRole;
import com.cherry.system.domain.vo.UserAuthRoleVo;
import com.cherry.system.mapper.SysRoleDeptMapper;
import com.cherry.system.mapper.SysUserMapper;
import com.cherry.system.mapper.SysUserRoleMapper;
import com.cherry.system.domain.vo.SysRoleVo;
import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryColumn;
import com.mybatisflex.core.query.QueryWrapper;
import org.springframework.context.annotation.Lazy;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static com.cherry.system.domain.table.SysRoleDeptTableDef.SYS_ROLE_DEPT;
import static com.cherry.system.domain.table.SysUserTableDef.SYS_USER;
import static com.cherry.system.domain.table.SysUserRoleTableDef.SYS_USER_ROLE;

/**
 * 用户服务（§5.2/§6.3）。实现 {@link LoginUserLoadPort}（TokenService miss 重建/refresh 降级回桥）+
 * 登录候选加载 {@link #loadForLogin} + {@link #buildUserContext} + CRUD（§8 system:user:*）。
 *
 * <p>tenant 上下文（§3.3）：
 * <ul>
 *   <li>{@link #loadByUserId}：caller（TokenService）已 {@code runAsTenant(tenantId)}，本方法仅按 userId 取 +
 *       构造 UserContext（roles/perms/dataScope/deptIdSet 按该租户隔离 join，§3.3）。</li>
 *   <li>{@link #loadForLogin}：登录期无 tenant 上下文，内部 {@code runAsTenant(tenantId)} 自闭环。</li>
 *   <li>{@link #buildUserContext}：caller 须 {@code runAsTenant(tenantId)}（登录由 AuthController 包裹，
 *       miss 重建由 TokenService 已包裹）。</li>
 * </ul>
 * 停用（status=1）/软删（Flex isLogicDelete 自动过滤 deleted=0）-> {@code loadByUserId} 返 null
 * -> validateToken 映射 {@code Invalid(USER_DISABLED)}（§3.3）。
 *
 * <p>P3「查后改」（§13 P3/P4 序列澄清）：点操作 update/delete/resetPwd/changeStatus 经 {@link #loadById}
 * 前置载入（{@code selectOneByQuery(WHERE id)}，越权/不存在->null->404）再 {@code update/delete WHERE id}。
 * P3 未注册 DataScopeDialect、跨 dept 越权返实体（非 404）；P4 注册后同代码透明接管（§5.4）。
 *
 * <p>{@code UserSessionPort} 经 {@code @Lazy} 注入：破 TokenService(constructor -> LoginUserLoadPort) ↔
 * SysUserService(implements LoginUserLoadPort -> UserSessionPort) 构造期循环依赖（§3.3 回桥）。
 */
@Service
public class SysUserService implements LoginUserLoadPort {

    /** sys_user 可排序字段白名单（§8） */
    public static final java.util.Set<String> SORTABLE_COLUMNS =
            java.util.Set.of("user_name", "create_time");

    private final SysUserMapper userMapper;
    private final SysRoleService roleService;
    private final SysMenuService menuService;
    private final SysDeptService deptService;
    private final SysRoleDeptMapper roleDeptMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final CherrySecurityProperties properties;
    private final PasswordEncoder passwordEncoder;
    private final UserSessionPort userSessionPort;
    private final PasswordPolicyService passwordPolicyService;

    public SysUserService(SysUserMapper userMapper, SysRoleService roleService, SysMenuService menuService,
                          SysDeptService deptService, SysRoleDeptMapper roleDeptMapper, SysUserRoleMapper userRoleMapper,
                          CherrySecurityProperties properties, PasswordEncoder passwordEncoder,
                          @Lazy UserSessionPort userSessionPort, PasswordPolicyService passwordPolicyService) {
        this.userMapper = userMapper;
        this.roleService = roleService;
        this.menuService = menuService;
        this.deptService = deptService;
        this.roleDeptMapper = roleDeptMapper;
        this.userRoleMapper = userRoleMapper;
        this.properties = properties;
        this.passwordEncoder = passwordEncoder;
        this.userSessionPort = userSessionPort;
        this.passwordPolicyService = passwordPolicyService;
    }

    // ---------------- LoginUserLoadPort ----------------

    @Override
    public UserContext loadByUserId(Long userId) {
        // caller（TokenService）已 runAsTenant；Flex 自动过滤 tenant_id + isLogicDelete。
        // sys_user 受约束表：经 forSelectByQuery（§5.4），无 auth-lookup 作用域则 fail-closed；
        // selectOneByQuery（不走 selectById 捷径）保证经 dialect，§5.4 查后改 load 纪律。
        SysUser user = UserContextHolder.runAsAuthLookup(() ->
                userMapper.selectOneByQuery(QueryWrapper.create().where(SYS_USER.ID.eq(userId))));
        if (user == null || (user.getStatus() != null && user.getStatus() == 1)) {
            return null;   // 停用/软删 -> null（§3.3）
        }
        return buildUserContext(user);
    }

    // ---------------- 登录 ----------------

    /**
     * 登录候选加载（§6.3）。tenant 内按 username 取；停用 / {@code __system__} 无密码 / 未找到 -> 返 null
     * （等时化由 AuthController dummy BCrypt 兜底，§6.3）。内部 {@code runAsTenant} 自闭环。
     *
     * <p>sys_user 受约束表（§5.4）：经 dialect {@code forSelectByQuery}，登录期无真实 UserContext ->
     * 推送 {@code authLookupScope}（dataScope=ALL 短路 dept 注入）防 fail-closed，§3.3/§16 不变量 b。
     */
    public SysUser loadForLogin(Long tenantId, String username) {
        if (tenantId == null || username == null || username.isBlank()) {
            return null;
        }
        return TenantContextHolder.runAsTenant(tenantId, () -> {
            SysUser user = UserContextHolder.runAsAuthLookup(() ->
                    userMapper.selectOneByQuery(
                            QueryWrapper.create().where(SYS_USER.USER_NAME.eq(username))));
            if (user == null) {
                return null;
            }
            if (user.getStatus() != null && user.getStatus() == 1) {
                return null;   // 停用拒登（与“停用即踢”互补：踢清存量、拒登挡新增，§6.3）
            }
            if (user.getPassword() == null || user.getPassword().isBlank()) {
                return null;   // __system__ 无密码哈希、拒登（§5.3）
            }
            return user;
        });
    }

    /**
     * 构造 {@link UserContext}（roles/perms/dataScope/deptIdSet；caller 须 runAsTenant，§6.3）。
     *
     * <ul>
     *   <li>roles：经 sys_user_role 取 role_key 集（供超管判定）。</li>
     *   <li>perms：经 sys_user_role -> sys_role_menu -> sys_menu 取权限码 union（§6.2）。</li>
     *   <li>dataScope：超管=ALL；否则多角色取最宽（min data_scope：1=全部最宽、2/3/4=dept 维度、5=仅本人，
     *       §6.2/§5.4）。无角色 -> SELF（5，fail-closed、P4 精化）。</li>
     *   <li>deptIdSet：dept 维度角色（2/3/4）的部门集 union（2=sys_role_dept、3=user.deptId、
     *       4=本部门及以下子树 {@link SysDeptService#resolveDeptIds}，§5.4）；ALL/SELF 角色不贡献。
     *       dept 维度角色在 deptIdSet 空时经 dialect 落 {@code 1=0}（fail-closed、暴露角色未配部门）。</li>
     * </ul>
     */
    public UserContext buildUserContext(SysUser user) {
        Long userId = user.getId();
        Long tenantId = user.getTenantId();

        List<SysRole> roles = roleService.selectRolesByUserId(userId);
        Set<String> roleKeys = roles.stream()
                .map(SysRole::getRoleKey)
                .filter(k -> k != null && !k.isBlank())
                .collect(Collectors.toSet());
        Set<String> perms = menuService.selectPermsByUserId(userId);

        boolean superAdmin = isSuperAdmin(tenantId, roleKeys);

        int dataScope;
        Set<Long> deptIdSet;
        if (superAdmin) {
            dataScope = UserContext.DATA_SCOPE_ALL;
            deptIdSet = Set.of();
        } else if (roles.isEmpty()) {
            dataScope = 5;   // 无角色 -> 仅本人（fail-closed、P4 精化；@pms 已挡端点，SELF 为兜底）
            deptIdSet = Set.of();
        } else {
            dataScope = roles.stream()
                    .map(SysRole::getDataScope)
                    .filter(Objects::nonNull)
                    .mapToInt(Integer::intValue)
                    .min().orElse(UserContext.DATA_SCOPE_ALL);
            deptIdSet = resolveDeptIdSet(user, roles);
        }
        return new UserContext(userId, tenantId, user.getUserName(), user.getDeptId(),
                deptIdSet, dataScope, roleKeys, perms, false);
    }

    // ---------------- CRUD（§8 system:user:*） ----------------

    /** 分页列表（§8；排序白名单、非法抛 400 不降级） */
    public Page<SysUser> selectPage(PageQuery pq, String userName, String phone, Integer status) {
        QueryWrapper qw = QueryWrapper.create();
        if (userName != null && !userName.isBlank()) {
            qw.and(SYS_USER.USER_NAME.like(userName));
        }
        if (phone != null && !phone.isBlank()) {
            qw.and(SYS_USER.PHONE.like(phone));
        }
        if (status != null) {
            qw.and(SYS_USER.STATUS.eq(status));
        }
        QueryColumn sortCol = resolveSortColumn(pq);
        if (sortCol != null) {
            qw.orderBy(pq.isDesc() ? sortCol.desc() : sortCol.asc());
        } else if (pq.hasOrderBy()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.illegal-sort-field", pq.getOrderByColumn());
        } else {
            qw.orderBy(SYS_USER.CREATE_TIME.desc());
        }
        return userMapper.paginate(new Page<>(pq.pageNum(), pq.pageSize()), qw);
    }

    /** 查后改载入（§5.4：selectOneByQuery WHERE id；越权/不存在->null） */
    public SysUser loadById(Long userId) {
        if (userId == null) {
            return null;
        }
        return userMapper.selectOneByQuery(QueryWrapper.create().where(SYS_USER.ID.eq(userId)));
    }

    /**
     * 新增（tenant_id 由 Flex TenantFactory 自动填[正常 admin]/超管显式置；password BCrypt 编码；
     * 可选分配角色，§8）。审计 create_by 由 AuditListener 填（§5.1）。
     */
    public Long insert(SysUser user, String rawPassword, List<Long> roleIds) {
        if (rawPassword == null || rawPassword.isBlank()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.password-required");
        }
        passwordPolicyService.validateStrength(rawPassword);
        user.setPassword(passwordEncoder.encode(rawPassword));
        user.setPasswordChangedAt(Instant.now());
        if (user.getStatus() == null) user.setStatus(0);
        userMapper.insert(user);
        if (roleIds != null && !roleIds.isEmpty()) {
            assignRoles(user.getId(), user.getTenantId(), roleIds);
        }
        return user.getId();
    }

    /**
     * 更新（查后改，§5.4）：载入（404 if null）-> 应用可变字段（不含 password/status，各走子操作）->
     * {@code update WHERE id + version}（409 if 0）。不踢人（profile 变更非 §6.3 kick 触发项）。
     */
    public void update(Long id, Long deptId, String userName, String nickName, String email,
                       String phone, Integer sex, String remark) {
        SysUser user = loadById(id);
        if (user == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.user");
        }
        if (deptId != null) user.setDeptId(deptId);
        if (userName != null) user.setUserName(userName);
        if (nickName != null) user.setNickName(nickName);
        if (email != null) user.setEmail(email);
        if (phone != null) user.setPhone(phone);
        if (sex != null) user.setSex(sex);
        if (remark != null) user.setRemark(remark);
        if (userMapper.update(user) == 0) {
            throw new BusinessException(ResultCode.OPTIMISTIC_LOCK_CONFLICT, "error.optimistic-lock");
        }
    }

    /**
     * 删除（查后改，§5.4）：逐个载入（404 if null）-> 禁删系统账号（§5.3）-> 踢人（软删即踢，§4.2）
     * -> 清 sys_user_role 关联 -> {@code deleteById}（软删）。
     */
    public void delete(List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        for (Long userId : userIds) {
            guardNotSystemUser(userId);
            SysUser user = loadById(userId);
            if (user == null) {
                throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity.id", "entity.user", userId);
            }
            userSessionPort.kickUser(userId);   // 软删即踢（§4.2）
            userRoleMapper.deleteByQuery(QueryWrapper.create().where(SYS_USER_ROLE.USER_ID.eq(userId)));
            userMapper.deleteById(userId);
        }
    }

    /** 重置密码（查后改 + 改密强制重登 kick，§6.3）。禁改系统账号。 */
    public void resetPwd(Long userId, String rawPassword) {
        if (rawPassword == null || rawPassword.isBlank()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.password-required");
        }
        guardNotSystemUser(userId);
        SysUser user = loadById(userId);
        if (user == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.user");
        }
        passwordPolicyService.validateStrength(rawPassword);
        passwordPolicyService.ensureNotReused(userId, rawPassword);
        String oldHash = user.getPassword();
        user.setPassword(passwordEncoder.encode(rawPassword));
        user.setPasswordChangedAt(Instant.now());
        if (userMapper.update(user) == 0) {
            throw new BusinessException(ResultCode.OPTIMISTIC_LOCK_CONFLICT, "error.optimistic-lock");
        }
        passwordPolicyService.archiveOldPassword(userId, oldHash);
        userSessionPort.kickUser(userId);   // 改密强制重登（§6.3）
    }

    /**
     * 用户自助改密（§6.3 安全加固）。校验旧密码 -> 强度+历史策略 -> 更新 + 归档旧哈希 -> 强制重登 kick。
     * 改密即踢全部会话（{@code kickUser} 唯一 kick 入口，§4.2），前端须重登。
     *
     * @param userId       操作者（当前登录用户 id）
     * @param oldPassword  旧密码明文
     * @param newPassword  新密码明文
     */
    public void changePassword(Long userId, String oldPassword, String newPassword) {
        if (oldPassword == null || oldPassword.isBlank() || newPassword == null || newPassword.isBlank()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.password-required");
        }
        guardNotSystemUser(userId);
        SysUser user = loadById(userId);
        if (user == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.user");
        }
        if (user.getPassword() == null || !passwordEncoder.matches(oldPassword, user.getPassword())) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.password-mismatch");
        }
        passwordPolicyService.validateStrength(newPassword);
        passwordPolicyService.ensureNotReused(userId, newPassword);
        String oldHash = user.getPassword();
        user.setPassword(passwordEncoder.encode(newPassword));
        user.setPasswordChangedAt(Instant.now());
        if (userMapper.update(user) == 0) {
            throw new BusinessException(ResultCode.OPTIMISTIC_LOCK_CONFLICT, "error.optimistic-lock");
        }
        passwordPolicyService.archiveOldPassword(userId, oldHash);
        userSessionPort.kickUser(userId);   // 改密强制重登（§6.3）
    }

    /** 改状态（查后改；停用即踢 §4.2、启用不踢） */
    public void changeStatus(Long userId, Integer status) {
        guardNotSystemUser(userId);
        SysUser user = loadById(userId);
        if (user == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.user");
        }
        user.setStatus(status);
        if (userMapper.update(user) == 0) {
            throw new BusinessException(ResultCode.OPTIMISTIC_LOCK_CONFLICT, "error.optimistic-lock");
        }
        if (status != null && status == 1) {
            userSessionPort.kickUser(userId);   // 停用即踢（§4.2）
        }
    }

    /** 用户-角色分配（替换 sys_user_role + 踢该用户重登生效，§5.4/§6.3） */
    public void authRole(Long userId, List<Long> roleIds) {
        guardNotSystemUser(userId);
        SysUser user = loadById(userId);
        if (user == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.user");
        }
        assignRoles(userId, user.getTenantId(), roleIds);
        userSessionPort.kickUser(userId);
    }

    /**
     * 用户-角色分配对话框初始化（§8）：回显当前 roleIds + 可选角色全集，均取自用户归属租户
     * （超管跨租户编辑经 {@code runAsTenant(user.tenantId)} 确保口径正确，§3.3）。
     *
     * @return {@link UserAuthRoleVo}；用户不存在抛 404、系统账号抛 422
     */
    public UserAuthRoleVo selectAuthRoleDetail(Long userId) {
        guardNotSystemUser(userId);
        SysUser user = loadById(userId);
        if (user == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.user");
        }
        return TenantContextHolder.runAsTenant(user.getTenantId(), () -> {
            List<Long> roleIds = userRoleMapper.selectListByQuery(
                            QueryWrapper.create().where(SYS_USER_ROLE.USER_ID.eq(userId)))
                    .stream().map(SysUserRole::getRoleId).toList();
            List<SysRoleVo> roles = roleService.selectListAll().stream()
                    .map(SysRoleVo::from).toList();
            return new UserAuthRoleVo(roleIds, roles);
        });
    }

    /** 刷新用户权限（admin 按钮：强制该用户全设备重登，§6.3/§4.2 唯一 kick 入口） */
    public void refreshPerms(Long userId) {
        guardNotSystemUser(userId);
        userSessionPort.kickUser(userId);
    }

    // ---------------- internals ----------------

    /** 替换用户角色关联（tenant_id 显式置、超管跨租户编辑亦正确，§3.3） */
    private void assignRoles(Long userId, Long tenantId, List<Long> roleIds) {
        userRoleMapper.deleteByQuery(QueryWrapper.create().where(SYS_USER_ROLE.USER_ID.eq(userId)));
        if (roleIds == null || roleIds.isEmpty()) {
            return;
        }
        for (Long roleId : roleIds) {
            SysUserRole ur = new SysUserRole();
            ur.setUserId(userId);
            ur.setRoleId(roleId);
            ur.setTenantId(tenantId);
            userRoleMapper.insert(ur);
        }
    }

    /** 禁操作系统账号 {@code __system__}（id=1，§5.3） */
    private void guardNotSystemUser(Long userId) {
        if (userId != null && userId == SecurityConstants.SYSTEM_USER_ID) {
            throw new BusinessException(ResultCode.BUSINESS_VIOLATION, "error.system-user-protected");
        }
    }

    /** 超管双门槛判定（§6.2）：平台租户 + 超管键同时命中。 */
    private boolean isSuperAdmin(Long tenantId, Set<String> roleKeys) {
        if (tenantId == null || !tenantId.equals(properties.getPlatformTenantId())) {
            return false;
        }
        return roleKeys != null && roleKeys.contains(properties.getSuperAdminRoleKey());
    }

    /**
     * dept 维度部门集（data_scope 2/3/4 的 union，§5.4）：
     * <ul>
     *   <li>2 CUSTOM：{@code sys_role_dept} 配置的部门。</li>
     *   <li>3 DEPT：用户自身 {@code dept_id}。</li>
     *   <li>4 DEPT_AND_CHILD：用户部门子树（{@link SysDeptService#resolveDeptIds}）。</li>
     * </ul>
     * 1（ALL）/5（SELF）不贡献 dept 维度（ALL 经 dialect 短路、SELF 走 create_by）。
     * 取宽口径 union（任一 dept 维度角色即注入 dept_id IN (...)，§6.2）。
     */
    private Set<Long> resolveDeptIdSet(SysUser user, List<SysRole> roles) {
        Set<Long> result = new HashSet<>();
        for (SysRole role : roles) {
            Integer ds = role.getDataScope();
            if (ds == null) {
                continue;
            }
            switch (ds) {
                case 2 -> result.addAll(customDeptIds(role.getId()));
                case 3 -> {
                    if (user.getDeptId() != null) {
                        result.add(user.getDeptId());
                    }
                }
                case 4 -> result.addAll(deptService.resolveDeptIds(user.getDeptId()));
                default -> { /* 1 ALL / 5 SELF：不贡献 dept 维度 */ }
            }
        }
        return result;
    }

    /** data_scope=2 自定义部门集（单角色 sys_role_dept，§5.4） */
    private Set<Long> customDeptIds(Long roleId) {
        return roleDeptMapper.selectListByQuery(
                        QueryWrapper.create().where(SYS_ROLE_DEPT.ROLE_ID.eq(roleId)))
                .stream()
                .map(SysRoleDept::getDeptId)
                .collect(Collectors.toSet());
    }

    /** 排序字段白名单 -> QueryColumn（§8） */
    private QueryColumn resolveSortColumn(PageQuery pq) {
        if (!pq.hasOrderBy()) {
            return null;
        }
        return switch (pq.getOrderByColumn().trim().toLowerCase(Locale.ROOT)) {
            case "user_name" -> SYS_USER.USER_NAME;
            case "create_time" -> SYS_USER.CREATE_TIME;
            default -> null;
        };
    }
}
