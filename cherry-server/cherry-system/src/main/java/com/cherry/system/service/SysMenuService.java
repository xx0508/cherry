package com.cherry.system.service;

import com.cherry.system.domain.SysMenu;
import com.cherry.system.domain.SysRoleMenu;
import com.cherry.system.domain.SysUserRole;
import com.cherry.system.domain.vo.MetaVo;
import com.cherry.system.domain.vo.RouterVo;
import com.cherry.system.mapper.SysMenuMapper;
import com.cherry.system.mapper.SysRoleMenuMapper;
import com.cherry.system.mapper.SysUserRoleMapper;
import com.mybatisflex.core.query.QueryWrapper;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static com.cherry.system.domain.table.SysMenuTableDef.SYS_MENU;
import static com.cherry.system.domain.table.SysRoleMenuTableDef.SYS_ROLE_MENU;
import static com.cherry.system.domain.table.SysUserRoleTableDef.SYS_USER_ROLE;

/**
 * 菜单/资源服务（§5.2/§6.2）。{@code sys_menu} 全局共享（无 tenant_id，各租户共用同一菜单/权限定义）；
 * {@code sys_role_menu/sys_user_role} 按租户隔离，caller 须在 tenant 上下文内（登录/请求期，§3.3）。
 *
 * <p>权限码取 {@code sys_menu.perms}，经 {@code sys_user_role -> sys_role_menu -> sys_menu} union（§6.2）。
 * 超管见全量菜单（新增菜单不影响超管路由放行，§6.2）；非超管仅见已授权菜单。
 */
@Service
public class SysMenuService {

    private final SysMenuMapper menuMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleMenuMapper roleMenuMapper;

    public SysMenuService(SysMenuMapper menuMapper, SysUserRoleMapper userRoleMapper,
                          SysRoleMenuMapper roleMenuMapper) {
        this.menuMapper = menuMapper;
        this.userRoleMapper = userRoleMapper;
        this.roleMenuMapper = roleMenuMapper;
    }

    /**
     * 用户权限码集（经 user_role -> role_menu -> menu union，§6.2）。
     * 不分超管：超管 bypass @pms、perms 按授权载入供非超管消费，§6.2。
     */
    public Set<String> selectPermsByUserId(Long userId) {
        Set<Long> menuIds = selectMenuIdsByUserId(userId);
        if (menuIds.isEmpty()) {
            return Set.of();
        }
        List<SysMenu> menus = menuMapper.selectListByIds(menuIds);
        return menus.stream()
                .map(SysMenu::getPerms)
                .filter(p -> p != null && !p.isBlank())
                .collect(Collectors.toSet());
    }

    /**
     * 路由树（§6.3 getRouters）。M 目录 + C 菜单（排除 F 按钮）+ status=0 + visible=0。
     *
     * @param userId      用户 id
     * @param superAdmin  超管则取全量菜单（新增菜单不影响超管路由，§6.2）
     */
    public List<RouterVo> getRouters(Long userId, boolean superAdmin) {
        List<SysMenu> menus = superAdmin
                ? selectAllMenus()
                : selectMenusByUserId(userId);
        List<SysMenu> routerMenus = menus.stream()
                .filter(m -> "M".equals(m.getMenuType()) || "C".equals(m.getMenuType()))
                .filter(m -> m.getStatus() == null || m.getStatus() == 0)
                .filter(m -> m.getVisible() == null || m.getVisible() == 0)
                .sorted(Comparator.comparing(m -> m.getOrderNum() == null ? 0 : m.getOrderNum()))
                .toList();
        return buildRouters(routerMenus, 0L);
    }

    // ---------------- internals ----------------

    /** 全量菜单（status=0，按 order_num；sys_menu 全局表、不受 tenant 过滤，§5.2） */
    private List<SysMenu> selectAllMenus() {
        return menuMapper.selectListByQuery(
                QueryWrapper.create().where(SYS_MENU.STATUS.eq(0)).orderBy(SYS_MENU.ORDER_NUM.asc()));
    }

    /** 非超管：经 user_role -> role_menu 取授权菜单（Flex 自动过滤 tenant_id，§5.4） */
    private List<SysMenu> selectMenusByUserId(Long userId) {
        Set<Long> menuIds = selectMenuIdsByUserId(userId);
        if (menuIds.isEmpty()) {
            return List.of();
        }
        return menuMapper.selectListByIds(menuIds);
    }

    /** 用户菜单 id 集（user_role -> role_menu，Flex 自动过滤 tenant_id） */
    private Set<Long> selectMenuIdsByUserId(Long userId) {
        if (userId == null) {
            return Set.of();
        }
        List<SysUserRole> userRoles = userRoleMapper.selectListByQuery(
                QueryWrapper.create().where(SYS_USER_ROLE.USER_ID.eq(userId)));
        if (userRoles.isEmpty()) {
            return Set.of();
        }
        Set<Long> roleIds = userRoles.stream().map(SysUserRole::getRoleId).collect(Collectors.toSet());
        List<SysRoleMenu> roleMenus = roleMenuMapper.selectListByQuery(
                QueryWrapper.create().where(SYS_ROLE_MENU.ROLE_ID.in(roleIds)));
        return roleMenus.stream().map(SysRoleMenu::getMenuId).collect(Collectors.toSet());
    }

    /** 递归构造路由树（parentId=0 为根） */
    private List<RouterVo> buildRouters(List<SysMenu> menus, Long parentId) {
        return menus.stream()
                .filter(m -> Objects.equals(m.getParentId(), parentId))
                .map(m -> {
                    List<RouterVo> children = buildRouters(menus, m.getId());
                    boolean noCache = m.getIsCache() == null || m.getIsCache() == 0;
                    MetaVo meta = new MetaVo(m.getMenuName(), m.getIcon(), noCache);
                    return new RouterVo(m.getMenuName(), m.getPath(), m.getComponent(), children, meta);
                })
                .toList();
    }
}
