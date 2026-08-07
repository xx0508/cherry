package com.cherry.system.service;

import com.cherry.common.core.PageQuery;
import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import com.cherry.framework.api.CurrentUserProvider;
import com.cherry.framework.api.UserContext;
import com.cherry.framework.security.login.LoginAttemptService;
import com.cherry.system.domain.SysLogininfor;
import com.cherry.system.mapper.SysLogininforMapper;
import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryColumn;
import com.mybatisflex.core.query.QueryWrapper;
import com.mybatisflex.core.query.RawQueryCondition;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

import static com.cherry.system.domain.table.SysLogininforTableDef.SYS_LOGININFOR;

/**
 * 登录日志服务（§5.2/§8 {@code monitor:logininfor:*}，P4）。{@code sys_logininfor} 按租户隔离（extends BaseAuditEntity、
 * tenant_id），{@code TenantFactory} 自动过滤；监控查询/删除/清空/解锁。
 *
 * <p>写由 {@code LogininforEventListener} 异步落库；本服务仅监控读/删/清空/解锁（reset-fail 清登录失败计数）。
 * 解锁仅当前租户（{@code CurrentUserProvider} 取 admin tenantId，防跨租户越权解锁，§8）。
 */
@Service
public class SysLogininforService {

    /** sys_logininfor 可排序字段白名单（§8） */
    public static final java.util.Set<String> SORTABLE_COLUMNS =
            java.util.Set.of("login_time", "create_time");

    private final SysLogininforMapper logininforMapper;
    private final LoginAttemptService loginAttemptService;
    private final CurrentUserProvider currentUserProvider;

    public SysLogininforService(SysLogininforMapper logininforMapper, LoginAttemptService loginAttemptService,
                                CurrentUserProvider currentUserProvider) {
        this.logininforMapper = logininforMapper;
        this.loginAttemptService = loginAttemptService;
        this.currentUserProvider = currentUserProvider;
    }

    /** 分页列表（§8；排序白名单、非法抛 400 不降级；TenantFactory 自动过滤本租户） */
    public Page<SysLogininfor> selectPage(PageQuery pq, String userName, String ipaddr, Integer status) {
        QueryWrapper qw = QueryWrapper.create();
        if (userName != null && !userName.isBlank()) {
            qw.and(SYS_LOGININFOR.USER_NAME.like(userName));
        }
        if (ipaddr != null && !ipaddr.isBlank()) {
            qw.and(SYS_LOGININFOR.IPADDR.like(ipaddr));
        }
        if (status != null) {
            qw.and(SYS_LOGININFOR.STATUS.eq(status));
        }
        QueryColumn sortCol = resolveSortColumn(pq);
        if (sortCol != null) {
            qw.orderBy(pq.isDesc() ? sortCol.desc() : sortCol.asc());
        } else if (pq.hasOrderBy()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.illegal-sort-field", pq.getOrderByColumn());
        } else {
            qw.orderBy(SYS_LOGININFOR.LOGIN_TIME.desc());
        }
        return logininforMapper.paginate(new Page<>(pq.pageNum(), pq.pageSize()), qw);
    }

    /** 删除（物理删，§5.1 日志表按期物理清理） */
    public void delete(List<Long> infoIds) {
        if (infoIds == null || infoIds.isEmpty()) {
            return;
        }
        for (Long id : infoIds) {
            logininforMapper.deleteById(id);
        }
    }

    /**
     * 清空（物理删，§5.1 日志表按期物理清理）。作用域与 list 同口径：
     * 普通用户 TenantFactory 追加 {@code tenant_id}（仅清本租户）；超管/系统空数组不加条件（跨租户清全量）。
     * 空条件触发 Flex update/delete 安全守卫，置恒真 {@code 1 = 1} 让 WHERE 非空、TenantFactory 仍可叠加 tenant_id（§3.3）。
     */
    public void clean() {
        logininforMapper.deleteByQuery(QueryWrapper.create().where(new RawQueryCondition("1 = 1")));
    }

    /**
     * 解锁（reset-fail，§8）：清登录失败计数（captcha 升级阈值归零）。
     * 仅当前租户（admin tenantId，防跨租户越权解锁，§8）。
     */
    public void unlock(String userName) {
        if (userName == null || userName.isBlank()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.username-required");
        }
        UserContext uc = currentUserProvider.current();
        if (uc == null || uc.tenantId() == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.no-tenant-context");
        }
        loginAttemptService.reset(uc.tenantId(), userName);
    }

    // ---------------- internals ----------------

    private QueryColumn resolveSortColumn(PageQuery pq) {
        if (!pq.hasOrderBy()) {
            return null;
        }
        return switch (pq.getOrderByColumn().trim().toLowerCase(Locale.ROOT)) {
            case "login_time" -> SYS_LOGININFOR.LOGIN_TIME;
            case "create_time" -> SYS_LOGININFOR.CREATE_TIME;
            default -> null;
        };
    }
}
