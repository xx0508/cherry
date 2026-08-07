package com.cherry.system.controller;

import com.cherry.common.core.Result;
import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import com.cherry.framework.log.BusinessType;
import com.cherry.framework.log.Log;
import com.cherry.system.domain.SysMenu;
import com.cherry.system.domain.vo.SysMenuVo;
import com.cherry.system.domain.vo.TreeSelectVo;
import com.cherry.system.service.SysMenuService;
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

import java.util.List;

/**
 * 菜单管理（§8 {@code /system/menu}）。{@code @PreAuthorize} 统经 {@code @pms}（§6.1/§3.2）。
 *
 * <p>{@code sys_menu} 全局共享（无 tenant_id，各租户共用，§5.2），CRUD 不涉租户/数据范围隔离。
 * 列表返平铺（树形前端构建）。**{@code perms} 只增不重命名**（§5.4 Inv11；改名致旧会话对新 @PreAuthorize 403、
 * 须 logout+login 非 refresh 恢复，§6.3）。
 */
@RestController
@RequestMapping("/system/menu")
public class SysMenuController {

    private final SysMenuService menuService;

    public SysMenuController(SysMenuService menuService) {
        this.menuService = menuService;
    }

    public record MenuBody(Long id, Long parentId, String menuName, Integer orderNum, String path,
                           String component, String menuType, Integer visible, Integer status,
                           String perms, String icon, Integer isCache) {}

    @GetMapping("/list")
    @PreAuthorize("@pms.hasPermission('system:menu:list')")
    public Result<List<SysMenuVo>> list(@RequestParam(required = false) String menuName,
                                        @RequestParam(required = false) Integer status) {
        return Result.ok(menuService.selectList(menuName, status).stream().map(SysMenuVo::from).toList());
    }

    @GetMapping("/{menuId}")
    @PreAuthorize("@pms.hasPermission('system:menu:query')")
    public Result<SysMenuVo> getInfo(@PathVariable Long menuId) {
        SysMenu menu = menuService.loadById(menuId);
        if (menu == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.menu");
        }
        return Result.ok(SysMenuVo.from(menu));
    }

    @PostMapping
    @Log(value = "菜单管理", businessType = BusinessType.INSERT)
    @PreAuthorize("@pms.hasPermission('system:menu:add')")
    public Result<Long> add(@RequestBody MenuBody body) {
        SysMenu m = new SysMenu();
        applyBody(m, body);
        return Result.ok(menuService.insert(m));
    }

    @PutMapping
    @Log(value = "菜单管理", businessType = BusinessType.UPDATE)
    @PreAuthorize("@pms.hasPermission('system:menu:edit')")
    public Result<Void> edit(@RequestBody MenuBody body) {
        if (body.id() == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.id-required", "entity.menu");
        }
        menuService.update(body.id(), body.parentId(), body.menuName(), body.orderNum(), body.path(),
                body.component(), body.menuType(), body.visible(), body.status(), body.perms(),
                body.icon(), body.isCache());
        return Result.ok();
    }

    @DeleteMapping("/{menuId}")
    @Log(value = "菜单管理", businessType = BusinessType.DELETE)
    @PreAuthorize("@pms.hasPermission('system:menu:remove')")
    public Result<Void> remove(@PathVariable Long menuId) {
        menuService.delete(menuId);
        return Result.ok();
    }

    /** treeselect：菜单树（§8，供角色表单菜单授权） */
    @GetMapping("/treeselect")
    @PreAuthorize("@pms.hasPermission('system:menu:query')")
    public Result<List<TreeSelectVo>> treeselect() {
        return Result.ok(menuService.treeselect());
    }

    // ---------------- internals ----------------

    private void applyBody(SysMenu m, MenuBody b) {
        m.setParentId(b.parentId());
        m.setMenuName(b.menuName());
        m.setOrderNum(b.orderNum());
        m.setPath(b.path());
        m.setComponent(b.component());
        m.setMenuType(b.menuType());
        m.setVisible(b.visible());
        m.setStatus(b.status());
        m.setPerms(b.perms());
        m.setIcon(b.icon());
        m.setIsCache(b.isCache());
    }
}
