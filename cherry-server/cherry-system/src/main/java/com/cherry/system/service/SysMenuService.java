package com.cherry.system.service;

import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import com.cherry.system.domain.SysMenu;
import com.cherry.system.domain.SysRoleMenu;
import com.cherry.system.domain.SysUserRole;
import com.cherry.system.domain.vo.MetaVo;
import com.cherry.system.domain.vo.RouterVo;
import com.cherry.system.domain.vo.TreeSelectVo;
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
 *
 * <p>P3「查后改」（§13 P3/P4 序列澄清）：sys_menu 全局表、无 tenant 过滤、亦无 dept 数据范围（sys_menu 在
 * {@code DataScopeTables.EXCLUDED}，§5.4），故 menu CRUD 不涉越权->404；点操作 update/delete 仅按 id 载入。
 */
@Service
public class SysMenuService {

    /** sys_menu 可排序字段白名单（§8） */
    public static final java.util.Set<String> SORTABLE_COLUMNS =
            java.util.Set.of("order_num", "create_time");

    private final SysMenuMapper menuMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleMenuMapper roleMenuMapper;

    public SysMenuService(SysMenuMapper menuMapper, SysUserRoleMapper userRoleMapper,
                          SysRoleMenuMapper roleMenuMapper) {
        this.menuMapper = menuMapper;
        this.userRoleMapper = userRoleMapper;
        this.roleMenuMapper = roleMenuMapper;
    }

    // ---------------- 权限/路由（登录载入，§6.2/§6.3） ----------------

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
                .sorted(Comparator.comparingInt(m -> m.getOrderNum() == null ? 0 : m.getOrderNum()))
                .toList();
        return buildRouters(routerMenus, 0L);
    }

    // ---------------- CRUD（§8 system:menu:*） ----------------

    /** 列表（按 order_num；树形由前端构建） */
    public List<SysMenu> selectList(String menuName, Integer status) {
        QueryWrapper qw = QueryWrapper.create();
        if (menuName != null && !menuName.isBlank()) {
            qw.and(SYS_MENU.MENU_NAME.like(menuName));
        }
        if (status != null) {
            qw.and(SYS_MENU.STATUS.eq(status));
        }
        qw.orderBy(SYS_MENU.ORDER_NUM.asc());
        return menuMapper.selectListByQuery(qw);
    }

    /** 查后改载入（§5.4：selectOneByQuery WHERE id；不存在->null->404） */
    public SysMenu loadById(Long menuId) {
        if (menuId == null) {
            return null;
        }
        return menuMapper.selectOneByQuery(QueryWrapper.create().where(SYS_MENU.ID.eq(menuId)));
    }

    /** 新增（sys_menu 全局表；create_by 由 AuditListener 填，§5.1） */
    public Long insert(SysMenu menu) {
        menuMapper.insert(menu);
        return menu.getId();
    }

    /**
     * 更新（查后改，§5.4）：载入（404 if null）-> 应用可变字段 -> {@code update WHERE id + version}（affected=0 -> 409）。
     *
     * <p>**{@code perms} 只增不重命名**（§5.4 Inv11）：此处允许编辑 perms 值，但重命名旧 perm 会使旧会话对新
     * {@code @PreAuthorize} 403（须 logout+login 非 refresh 恢复，§6.3）--运维须按「新增+废弃旧+同步部署+kick」处理。
     */
    public void update(Long id, Long parentId, String menuName, Integer orderNum, String path, String component,
                       String menuType, Integer visible, Integer status, String perms, String icon, Integer isCache) {
        SysMenu menu = loadById(id);
        if (menu == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.menu");
        }
        if (parentId != null) {
            if (parentId.equals(id)) {
                throw new BusinessException(ResultCode.BUSINESS_VIOLATION, "error.menu-parent-self");
            }
            menu.setParentId(parentId);
        }
        if (menuName != null) menu.setMenuName(menuName);
        if (orderNum != null) menu.setOrderNum(orderNum);
        if (path != null) menu.setPath(path);
        if (component != null) menu.setComponent(component);
        if (menuType != null) menu.setMenuType(menuType);
        if (visible != null) menu.setVisible(visible);
        if (status != null) menu.setStatus(status);
        if (perms != null) menu.setPerms(perms);
        if (icon != null) menu.setIcon(icon);
        if (isCache != null) menu.setIsCache(isCache);
        if (menuMapper.update(menu) == 0) {
            throw new BusinessException(ResultCode.OPTIMISTIC_LOCK_CONFLICT, "error.optimistic-lock");
        }
    }

    /** 删除（查后改，§5.4）：载入（404 if null）-> 校验无子菜单 -> {@code deleteById}（软删）。 */
    public void delete(Long menuId) {
        SysMenu menu = loadById(menuId);
        if (menu == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.menu");
        }
        if (menuMapper.selectCountByQuery(QueryWrapper.create().where(SYS_MENU.PARENT_ID.eq(menuId))) > 0) {
            throw new BusinessException(ResultCode.BUSINESS_VIOLATION, "error.menu-has-children");
        }
        // sys_role_menu 引用残留无害（menu 软删后 selectListByIds 不返、perm 自然失效，§5.4）
        menuMapper.deleteById(menuId);
    }

    /** treeselect：菜单树（§8，供角色表单菜单授权） */
    public List<TreeSelectVo> treeselect() {
        return buildSelectTree(selectAllMenus(), 0L);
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

    /** 递归构造 treeselect 树 */
    private List<TreeSelectVo> buildSelectTree(List<SysMenu> menus, Long parentId) {
        return menus.stream()
                .filter(m -> Objects.equals(m.getParentId(), parentId))
                .map(m -> new TreeSelectVo(m.getId(), m.getMenuName(), buildSelectTree(menus, m.getId())))
                .toList();
    }
}
