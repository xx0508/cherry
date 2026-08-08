package com.cherry.system.controller;

import com.cherry.common.core.PageQuery;
import com.cherry.common.core.PageResult;
import com.cherry.common.core.Result;
import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import com.cherry.framework.api.CurrentUserProvider;
import com.cherry.framework.api.UserContext;
import com.cherry.framework.log.BusinessType;
import com.cherry.framework.log.Log;
import com.cherry.system.domain.SysUser;
import com.cherry.system.domain.vo.SysUserVo;
import com.cherry.system.domain.vo.UserAuthRoleVo;
import com.cherry.system.service.SysUserService;
import com.mybatisflex.core.paginate.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;

/**
 * 用户管理（§8 {@code /system/user}）。{@code @PreAuthorize} 统经 {@code @pms}（§6.1/§3.2 ArchUnit）。
 *
 * <p>**P3 查后改**（§13 P3/P4）：点操作 update/delete/resetPwd/changeStatus 经 service {@code loadById}
 * 前置 {@code selectOneByQuery(WHERE id)} 载入（越权/不存在->null->404）再 {@code update/delete WHERE id}。
 * P3 未注册 DataScopeDialect，跨 dept 越权返实体（非 404）；P4 注册后同代码透明接管（§5.4）。越权->404 留 P4。
 *
 * <p>tenant 上下文：请求期 TokenAuthFilter 已推 UserContextHolder + SecurityContext，Flex TenantFactory
 * 自动过滤 tenant_id（§3.3）；超管跨租户见全量。list/get 返 {@link SysUserVo}（不暴露 password，§6）。
 */
@RestController
@RequestMapping("/system/user")
public class SysUserController {

    private final SysUserService userService;
    private final CurrentUserProvider currentUserProvider;

    public SysUserController(SysUserService userService, CurrentUserProvider currentUserProvider) {
        this.userService = userService;
        this.currentUserProvider = currentUserProvider;
    }

    // ---------------- 请求体（内聚于控制器，与 AuthController.LoginRequest 同口径） ----------------

    /** 用户新增/编辑体（add 需 password；edit 忽略 password[走 resetPwd]、roleIds[走 authRole]） */
    public record UserBody(Long id, Long tenantId, Long deptId, String userName, String nickName, String email,
                           String phone, Integer sex, String password, Integer status, String remark,
                           List<Long> roleIds) {}

    public record ResetPwdBody(Long userId, String password) {}

    public record StatusBody(Long userId, Integer status) {}

    public record AuthRoleBody(Long userId, List<Long> roleIds) {}

    /** 自助改密体（§6.3：旧密码 + 新密码） */
    public record UpdatePwdBody(String oldPassword, String newPassword) {}

    // ---------------- CRUD ----------------

    @GetMapping("/list")
    @PreAuthorize("@pms.hasPermission('system:user:list')")
    public PageResult<SysUserVo> list(PageQuery pq,
                                      @RequestParam(required = false) String userName,
                                      @RequestParam(required = false) String phone,
                                      @RequestParam(required = false) Integer status) {
        Page<SysUser> page = userService.selectPage(pq, userName, phone, status);
        return PageResult.of(
                page.getRecords().stream().map(SysUserVo::from).toList(),
                page.getTotalRow());
    }

    @GetMapping("/{userId}")
    @PreAuthorize("@pms.hasPermission('system:user:query')")
    public Result<SysUserVo> getInfo(@PathVariable Long userId) {
        SysUser user = userService.loadById(userId);
        if (user == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.user");
        }
        return Result.ok(SysUserVo.from(user));
    }

    @PostMapping
    @Log(value = "用户管理", businessType = BusinessType.INSERT)
    @PreAuthorize("@pms.hasPermission('system:user:add')")
    public Result<Long> add(@RequestBody UserBody body) {
        SysUser u = new SysUser();
        u.setTenantId(body.tenantId());   // 正常 admin 留 null 由 Flex 填；超管跨租户显式置（§3.3）
        u.setDeptId(body.deptId());
        u.setUserName(body.userName());
        u.setNickName(body.nickName());
        u.setEmail(body.email());
        u.setPhone(body.phone());
        u.setSex(body.sex());
        u.setStatus(body.status());
        u.setRemark(body.remark());
        Long id = userService.insert(u, body.password(), body.roleIds());
        return Result.ok(id);
    }

    @PutMapping
    @Log(value = "用户管理", businessType = BusinessType.UPDATE)
    @PreAuthorize("@pms.hasPermission('system:user:edit')")
    public Result<Void> edit(@RequestBody UserBody body) {
        if (body.id() == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.id-required", "entity.user");
        }
        userService.update(body.id(), body.deptId(), body.userName(), body.nickName(),
                body.email(), body.phone(), body.sex(), body.remark());
        return Result.ok();
    }

    @DeleteMapping("/{userIds}")
    @Log(value = "用户管理", businessType = BusinessType.DELETE)
    @PreAuthorize("@pms.hasPermission('system:user:remove')")
    public Result<Void> remove(@PathVariable String userIds) {
        userService.delete(parseIds(userIds));
        return Result.ok();
    }

    // ---------------- 子操作（§8） ----------------

    @PutMapping("/resetPwd")
    @Log(value = "用户管理", businessType = BusinessType.UPDATE)
    @PreAuthorize("@pms.hasPermission('system:user:resetPwd')")
    public Result<Void> resetPwd(@RequestBody ResetPwdBody body) {
        userService.resetPwd(body.userId(), body.password());
        return Result.ok();
    }

    /**
     * 用户自助改密（§6.3 安全加固）。校验旧密码 + 强度/历史策略 + 改密强制重登 kick。
     * 认证即可调用（TokenAuthFilter 守护 /system/**）、无功能权限码（操作自身账号非管理权限）。
     */
    @PutMapping("/profile/updatePwd")
    public Result<Void> updatePwd(@RequestBody UpdatePwdBody body) {
        UserContext uc = currentUserProvider.current();
        if (uc == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "error.unauthorized");
        }
        userService.changePassword(uc.userId(), body.oldPassword(), body.newPassword());
        return Result.ok();
    }

    @PutMapping("/changeStatus")
    @Log(value = "用户管理", businessType = BusinessType.UPDATE)
    @PreAuthorize("@pms.hasPermission('system:user:changeStatus')")
    public Result<Void> changeStatus(@RequestBody StatusBody body) {
        userService.changeStatus(body.userId(), body.status());
        return Result.ok();
    }

    /** 用户-角色分配（§8 authRole 子操作；踢该用户重登生效，§5.4） */
    @PutMapping("/authRole")
    @Log(value = "用户管理", businessType = BusinessType.GRANT)
    @PreAuthorize("@pms.hasPermission('system:user:edit')")
    public Result<Void> authRole(@RequestBody AuthRoleBody body) {
        userService.authRole(body.userId(), body.roleIds());
        return Result.ok();
    }

    /** 用户-角色分配对话框初始化（§8：当前 roleIds + 可选角色全集，均取自用户归属租户）。 */
    @GetMapping("/authRole/{userId}")
    @PreAuthorize("@pms.hasPermission('system:user:query')")
    public Result<UserAuthRoleVo> authRoleDetail(@PathVariable Long userId) {
        return Result.ok(userService.selectAuthRoleDetail(userId));
    }

    /** 刷新用户权限（admin 按钮：强制该用户全设备重登，§6.3/§4.2 唯一 kick 入口） */
    @PutMapping("/refreshPerms/{userId}")
    @PreAuthorize("@pms.hasPermission('system:user:edit')")
    public Result<Void> refreshPerms(@PathVariable Long userId) {
        userService.refreshPerms(userId);
        return Result.ok();
    }

    // ---------------- internals ----------------

    /** 解析逗号分隔 id 串（{@code DELETE /{userIds}} 批量，§8） */
    private static List<Long> parseIds(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Long::valueOf)
                .toList();
    }
}
