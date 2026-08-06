package com.cherry.system.controller;

import com.cherry.common.core.PageQuery;
import com.cherry.common.core.PageResult;
import com.cherry.common.core.Result;
import com.cherry.framework.log.BusinessType;
import com.cherry.framework.log.Log;
import com.cherry.system.domain.SysOperLog;
import com.cherry.system.domain.vo.SysOperLogVo;
import com.cherry.system.service.SysOperLogService;
import com.mybatisflex.core.paginate.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;

/**
 * 操作日志监控（§8 {@code /monitor/operlog}）。{@code @PreAuthorize} 统经 {@code @pms}（§6.1）。
 * list/delete/clean（§8）；{@code sys_oper_log} 按租户隔离（TenantFactory 自动过滤，§5.2）。
 */
@RestController
@RequestMapping("/monitor/operlog")
public class SysOperLogController {

    private final SysOperLogService operLogService;

    public SysOperLogController(SysOperLogService operLogService) {
        this.operLogService = operLogService;
    }

    @GetMapping("/list")
    @PreAuthorize("@pms.hasPermission('monitor:operlog:list')")
    public PageResult<SysOperLogVo> list(PageQuery pq,
                                         @RequestParam(required = false) String title,
                                         @RequestParam(required = false) String operName,
                                         @RequestParam(required = false) Integer businessType,
                                         @RequestParam(required = false) Integer status) {
        Page<SysOperLog> page = operLogService.selectPage(pq, title, operName, businessType, status);
        return PageResult.of(
                page.getRecords().stream().map(SysOperLogVo::from).toList(),
                page.getTotalRow());
    }

    @DeleteMapping("/{operIds}")
    @Log(value = "操作日志", businessType = BusinessType.DELETE)
    @PreAuthorize("@pms.hasPermission('monitor:operlog:remove')")
    public Result<Void> remove(@PathVariable String operIds) {
        operLogService.delete(parseIds(operIds));
        return Result.ok();
    }

    @DeleteMapping("/clean")
    @Log(value = "操作日志", businessType = BusinessType.CLEAN)
    @PreAuthorize("@pms.hasPermission('monitor:operlog:clean')")
    public Result<Void> clean() {
        operLogService.clean();
        return Result.ok();
    }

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
