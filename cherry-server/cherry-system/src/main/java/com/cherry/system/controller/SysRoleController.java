package com.cherry.system.controller;

import com.cherry.common.core.PageQuery;
import com.cherry.common.core.PageResult;
import com.cherry.common.core.Result;
import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import com.cherry.framework.log.BusinessType;
import com.cherry.framework.log.Log;
import com.cherry.system.domain.SysRole;
import com.cherry.system.domain.vo.SysRoleDetailVo;
import com.cherry.system.domain.vo.SysRoleVo;
import com.cherry.system.service.SysRoleService;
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
 * 角色管理（§8 {@code /system/role}）。{@code @PreAuthorize} 统经 {@code @pms}（§6.1/§3.2）。
 *
 * <p>**P3 查后改**（§13 P3/P4）：点操作 update/delete/changeStatus/dataScope/authRole 经 service
 * {@code loadById} 前置载入（越权/不存在->null->404）再 {@code update/delete WHERE id}。越权->404 留 P4。
 *
 * <p>**超管保护**（§6.2）：非平台租户禁用超管 role_key（service 守卫）；超管角色本身禁删/禁停用。
 *
 * <p>**角色变更扇出**（§5.4/§6.3）：dataScope/authRole/changeStatus/delete 变更 -> service 枚举受影响用户
 * 逐个 {@code kickUser}（会话内不刷新、强制重登）。
 */
@RestController
@RequestMapping("/system/role")
public class SysRoleController {

    private final SysRoleService roleService;

    public SysRoleController(SysRoleService roleService) {
        this.roleService = roleService;
    }

    // ---------------- 请求体 ----------------

    public record RoleBody(Long id, String roleName, String roleKey, Integer roleSort,
                           Integer menuCheckStrictly, Integer deptCheckStrictly) {}

    public record StatusBody(Long roleId, Integer status) {}

    public record DataScopeBody(Long roleId, Integer dataScope, List<Long> deptIds) {}

    public record AuthRoleBody(Long roleId, List<Long> menuIds) {}

    // ---------------- CRUD ----------------

    @GetMapping("/list")
    @PreAuthorize("@pms.hasPermission('system:role:list')")
    public PageResult<SysRoleVo> list(PageQuery pq,
                                      @RequestParam(required = false) String roleName,
                                      @RequestParam(required = false) String roleKey,
                                      @RequestParam(required = false) Integer status) {
        Page<SysRole> page = roleService.selectPage(pq, roleName, roleKey, status);
        return PageResult.of(
                page.getRecords().stream().map(SysRoleVo::from).toList(),
                page.getTotalRow());
    }

    @GetMapping("/{roleId}")
    @PreAuthorize("@pms.hasPermission('system:role:query')")
    public Result<SysRoleDetailVo> getInfo(@PathVariable Long roleId) {
        SysRoleDetailVo detail = roleService.selectDetail(roleId);
        if (detail == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.role");
        }
        return Result.ok(detail);
    }

    @PostMapping
    @Log(value = "角色管理", businessType = BusinessType.INSERT)
    @PreAuthorize("@pms.hasPermission('system:role:add')")
    public Result<Long> add(@RequestBody RoleBody body) {
        SysRole r = new SysRole();
        r.setRoleName(body.roleName());
        r.setRoleKey(body.roleKey());
        r.setRoleSort(body.roleSort());
        r.setMenuCheckStrictly(body.menuCheckStrictly());
        r.setDeptCheckStrictly(body.deptCheckStrictly());
        return Result.ok(roleService.insert(r));
    }

    @PutMapping
    @Log(value = "角色管理", businessType = BusinessType.UPDATE)
    @PreAuthorize("@pms.hasPermission('system:role:edit')")
    public Result<Void> edit(@RequestBody RoleBody body) {
        if (body.id() == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.id-required", "entity.role");
        }
        roleService.update(body.id(), body.roleName(), body.roleKey(), body.roleSort(),
                body.menuCheckStrictly(), body.deptCheckStrictly());
        return Result.ok();
    }

    @DeleteMapping("/{roleIds}")
    @Log(value = "角色管理", businessType = BusinessType.DELETE)
    @PreAuthorize("@pms.hasPermission('system:role:remove')")
    public Result<Void> remove(@PathVariable String roleIds) {
        roleService.delete(parseIds(roleIds));
        return Result.ok();
    }

    // ---------------- 子操作（§8） ----------------

    @PutMapping("/changeStatus")
    @Log(value = "角色管理", businessType = BusinessType.UPDATE)
    @PreAuthorize("@pms.hasPermission('system:role:changeStatus')")
    public Result<Void> changeStatus(@RequestBody StatusBody body) {
        roleService.changeStatus(body.roleId(), body.status());
        return Result.ok();
    }

    /** 数据范围配置（§5.4/§8 dataScope：设 data_scope + 自定义部门集 + 踢受影响用户） */
    @PutMapping("/dataScope")
    @Log(value = "角色管理", businessType = BusinessType.GRANT)
    @PreAuthorize("@pms.hasPermission('system:role:edit')")
    public Result<Void> dataScope(@RequestBody DataScopeBody body) {
        roleService.updateDataScope(body.roleId(), body.dataScope(), body.deptIds());
        return Result.ok();
    }

    /** 角色-菜单分配（§13 P3 角色-菜单：替换 sys_role_menu + 踢受影响用户，§5.4） */
    @PutMapping("/authRole")
    @Log(value = "角色管理", businessType = BusinessType.GRANT)
    @PreAuthorize("@pms.hasPermission('system:role:edit')")
    public Result<Void> authRole(@RequestBody AuthRoleBody body) {
        roleService.updateRoleMenu(body.roleId(), body.menuIds());
        return Result.ok();
    }

    // ---------------- internals ----------------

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
