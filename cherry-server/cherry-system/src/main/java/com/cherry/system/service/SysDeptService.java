package com.cherry.system.service;

import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import com.cherry.system.domain.SysDept;
import com.cherry.system.domain.vo.TreeSelectVo;
import com.cherry.system.mapper.SysDeptMapper;
import com.cherry.system.mapper.SysUserMapper;
import com.mybatisflex.core.query.QueryWrapper;
import org.springframework.stereotype.Service;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static com.cherry.system.domain.table.SysDeptTableDef.SYS_DEPT;
import static com.cherry.system.domain.table.SysUserTableDef.SYS_USER;

/**
 * 部门服务（§5.2/§5.4）。{@code sys_dept} 按租户隔离，caller 须在 tenant 上下文内（请求期经
 * {@code SecurityTenantProvider} 回退 LoginUser.tenantId，§3.3）。Flex TenantFactory 自动过滤 tenant_id。
 *
 * <p>P3「查后改」（§13 P3/P4 序列澄清）：点操作 update/delete 经 {@link #loadById} 前置载入
 * （{@code selectOneByQuery(WHERE id)}，越权/不存在->null->404）再 {@code update/delete WHERE id}。
 * P3 未注册 DataScopeDialect、{@code selectOneByQuery} 不注入 dept 条件、跨 dept 越权返实体（非 404）；
 * P4 注册 dialect 后同代码透明接管、越权->null->404（代码不改，§5.4）。
 */
@Service
public class SysDeptService {

    /** sys_dept 可排序字段白名单（§8 ORDER BY 列名不可参数化，防注入） */
    public static final java.util.Set<String> SORTABLE_COLUMNS =
            java.util.Set.of("order_num", "create_time");

    private final SysDeptMapper deptMapper;
    private final SysUserMapper userMapper;

    public SysDeptService(SysDeptMapper deptMapper, SysUserMapper userMapper) {
        this.deptMapper = deptMapper;
        this.userMapper = userMapper;
    }

    /** 列表（按 order_num；树形由前端构建，后端返平铺，§8） */
    public List<SysDept> selectList(String deptName, Integer status) {
        QueryWrapper qw = QueryWrapper.create();
        if (deptName != null && !deptName.isBlank()) {
            qw.and(SYS_DEPT.DEPT_NAME.like(deptName));
        }
        if (status != null) {
            qw.and(SYS_DEPT.STATUS.eq(status));
        }
        qw.orderBy(SYS_DEPT.ORDER_NUM.asc());
        return deptMapper.selectListByQuery(qw);
    }

    /** 全量（status=0，treeselect 用） */
    public List<SysDept> selectAll() {
        return deptMapper.selectListByQuery(
                QueryWrapper.create().where(SYS_DEPT.STATUS.eq(0)).orderBy(SYS_DEPT.ORDER_NUM.asc()));
    }

    /** 查后改载入（§5.4：selectOneByQuery WHERE id；越权/不存在->null） */
    public SysDept loadById(Long deptId) {
        if (deptId == null) {
            return null;
        }
        return deptMapper.selectOneByQuery(QueryWrapper.create().where(SYS_DEPT.ID.eq(deptId)));
    }

    /** 新增（tenant_id/create_by 由 Flex TenantFactory + AuditListener 自动填，§3.3/§5.1） */
    public Long insert(SysDept dept) {
        deptMapper.insert(dept);
        return dept.getId();
    }

    /**
     * 更新（查后改，§5.4）：先 {@link #loadById} 载入（404 if null），应用可变字段，{@code update WHERE id + version}
     * 乐观锁（affected=0 -> 409）。
     */
    public void update(Long id, Long parentId, String deptName, Integer orderNum, Integer status) {
        SysDept dept = loadById(id);
        if (dept == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.dept");
        }
        if (parentId != null) {
            if (parentId.equals(id)) {
                throw new BusinessException(ResultCode.BUSINESS_VIOLATION, "error.dept-parent-self");
            }
            dept.setParentId(parentId);
        }
        if (deptName != null) dept.setDeptName(deptName);
        if (orderNum != null) dept.setOrderNum(orderNum);
        if (status != null) dept.setStatus(status);
        if (deptMapper.update(dept) == 0) {
            throw new BusinessException(ResultCode.OPTIMISTIC_LOCK_CONFLICT, "error.optimistic-lock");
        }
    }

    /**
     * 删除（查后改，§5.4）：载入（404 if null）-> 校验无子部门、无关联用户 -> {@code deleteById}。
     */
    public void delete(Long deptId) {
        SysDept dept = loadById(deptId);
        if (dept == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.dept");
        }
        if (deptMapper.selectCountByQuery(QueryWrapper.create().where(SYS_DEPT.PARENT_ID.eq(deptId))) > 0) {
            throw new BusinessException(ResultCode.BUSINESS_VIOLATION, "error.dept-has-children");
        }
        if (userMapper.selectCountByQuery(QueryWrapper.create().where(SYS_USER.DEPT_ID.eq(deptId))) > 0) {
            throw new BusinessException(ResultCode.BUSINESS_VIOLATION, "error.dept-has-users");
        }
        deptMapper.deleteById(deptId);
    }

    /** treeselect：部门树（§8，供角色 dataScope 表单） */
    public List<TreeSelectVo> treeselect() {
        return buildTree(selectAll(), 0L);
    }

    /**
     * 部门子树解析（data_scope=4 本部门及以下，§5.4）：返 {@code deptId} 自身 + 所有后代 deptId。
     *
     * <p>caller 须在 tenant 上下文内（{@code SysUserService.buildUserContext} 经
     * {@link com.cherry.framework.api.UserContextHolder#runAsAuthLookup} / 请求期 TenantContextHolder，
     * Flex TenantFactory 自动过滤 sys_dept.tenant_id）。{@code sys_dept} 在
     * {@code DataScopeTables.EXCLUDED}，dialect 不注入 dept 条件，故全量载入后内存 BFS 无副作用。
     * {@code deptId=null}（用户无部门）-> 空集（role data_scope=4 在 deptIdSet 空时经 dialect 落 {@code 1=0}，fail-closed）。
     */
    public Set<Long> resolveDeptIds(Long deptId) {
        if (deptId == null) {
            return Set.of();
        }
        List<SysDept> all = deptMapper.selectListByQuery(QueryWrapper.create());
        java.util.Map<Long, List<Long>> children = new java.util.HashMap<>();
        for (SysDept d : all) {
            Long pid = d.getParentId();
            if (pid != null) {
                children.computeIfAbsent(pid, k -> new java.util.ArrayList<>()).add(d.getId());
            }
        }
        Set<Long> result = new LinkedHashSet<>();
        Deque<Long> queue = new ArrayDeque<>();
        queue.add(deptId);
        while (!queue.isEmpty()) {
            Long cur = queue.poll();
            if (result.add(cur)) {
                List<Long> kids = children.get(cur);
                if (kids != null) {
                    queue.addAll(kids);
                }
            }
        }
        return result;
    }

    // ---------------- internals ----------------

    private List<TreeSelectVo> buildTree(List<SysDept> depts, Long parentId) {
        return depts.stream()
                .filter(d -> Objects.equals(d.getParentId(), parentId))
                .sorted(Comparator.comparingInt(d -> d.getOrderNum() == null ? 0 : d.getOrderNum()))
                .map(d -> new TreeSelectVo(d.getId(), d.getDeptName(), buildTree(depts, d.getId())))
                .toList();
    }
}
