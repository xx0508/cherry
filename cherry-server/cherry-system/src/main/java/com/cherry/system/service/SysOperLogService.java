package com.cherry.system.service;

import com.cherry.common.core.PageQuery;
import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import com.cherry.system.domain.SysOperLog;
import com.cherry.system.mapper.SysOperLogMapper;
import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryColumn;
import com.mybatisflex.core.query.QueryWrapper;
import com.mybatisflex.core.query.RawQueryCondition;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

import static com.cherry.system.domain.table.SysOperLogTableDef.SYS_OPER_LOG;

/**
 * 操作日志服务（§5.2/§8 {@code monitor:operlog:*}，P4）。{@code sys_oper_log} 按租户隔离（extends BaseAuditEntity、
 * tenant_id），{@code TenantFactory} 自动过滤；监控查询/删除/清空。{@code sys_oper_log} 在
 * {@code DataScopeTables.EXCLUDED}（dept 无关），dialect 不注入。
 *
 * <p>写由 {@code OperLogEventListener} 异步落库；本服务仅监控读/删/清空（物理删，非软删--日志表按期物理清理，§5.1）。
 */
@Service
public class SysOperLogService {

    /** sys_oper_log 可排序字段白名单（§8） */
    public static final java.util.Set<String> SORTABLE_COLUMNS =
            java.util.Set.of("create_time", "oper_time");

    private final SysOperLogMapper operLogMapper;

    public SysOperLogService(SysOperLogMapper operLogMapper) {
        this.operLogMapper = operLogMapper;
    }

    /** 分页列表（§8；排序白名单、非法抛 400 不降级；TenantFactory 自动过滤本租户） */
    public Page<SysOperLog> selectPage(PageQuery pq, String title, String operName,
                                       Integer businessType, Integer status) {
        QueryWrapper qw = QueryWrapper.create();
        if (title != null && !title.isBlank()) {
            qw.and(SYS_OPER_LOG.TITLE.like(title));
        }
        if (operName != null && !operName.isBlank()) {
            qw.and(SYS_OPER_LOG.OPER_NAME.like(operName));
        }
        if (businessType != null) {
            qw.and(SYS_OPER_LOG.BUSINESS_TYPE.eq(businessType));
        }
        if (status != null) {
            qw.and(SYS_OPER_LOG.STATUS.eq(status));
        }
        QueryColumn sortCol = resolveSortColumn(pq);
        if (sortCol != null) {
            qw.orderBy(pq.isDesc() ? sortCol.desc() : sortCol.asc());
        } else if (pq.hasOrderBy()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.illegal-sort-field", pq.getOrderByColumn());
        } else {
            qw.orderBy(SYS_OPER_LOG.OPER_TIME.desc());
        }
        return operLogMapper.paginate(new Page<>(pq.pageNum(), pq.pageSize()), qw);
    }

    /** 删除（物理删，§5.1 日志表按期物理清理） */
    public void delete(List<Long> operIds) {
        if (operIds == null || operIds.isEmpty()) {
            return;
        }
        for (Long id : operIds) {
            operLogMapper.deleteById(id);
        }
    }

    /**
     * 清空（物理删，§5.1 日志表按期物理清理）。作用域与 list 同口径：
     * 普通用户 TenantFactory 追加 {@code tenant_id}（仅清本租户）；超管/系统 TenantFactory 空数组不加条件（跨租户清全量）。
     * 注：空 QueryWrapper 触发 Flex「update/delete 条件不能全为空」安全守卫，须置恒真条件让 WHERE 非空、
     * TenantFactory 仍可在其上叠加 tenant_id（{@code WHERE 1 = 1 AND tenant_id = ?}，§3.3）。
     */
    public void clean() {
        operLogMapper.deleteByQuery(QueryWrapper.create().where(new RawQueryCondition("1 = 1")));
    }

    // ---------------- internals ----------------

    private QueryColumn resolveSortColumn(PageQuery pq) {
        if (!pq.hasOrderBy()) {
            return null;
        }
        return switch (pq.getOrderByColumn().trim().toLowerCase(Locale.ROOT)) {
            case "create_time" -> SYS_OPER_LOG.CREATE_TIME;
            case "oper_time" -> SYS_OPER_LOG.OPER_TIME;
            default -> null;
        };
    }
}
