package com.cherry.system.controller;

import com.cherry.common.core.PageQuery;
import com.cherry.common.core.PageResult;
import com.cherry.common.core.Result;
import com.cherry.framework.log.BusinessType;
import com.cherry.framework.log.Log;
import com.cherry.system.domain.SysLogininfor;
import com.cherry.system.domain.vo.SysLogininforVo;
import com.cherry.system.service.SysLogininforService;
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
 * 登录日志监控（§8 {@code /monitor/logininfor}）。{@code @PreAuthorize} 统经 {@code @pms}（§6.1）。
 * list/delete/clean/unlock(reset-fail，§8)；{@code sys_logininfor} 按租户隔离（TenantFactory 自动过滤，§5.2）。
 */
@RestController
@RequestMapping("/monitor/logininfor")
public class SysLogininforController {

    private final SysLogininforService logininforService;

    public SysLogininforController(SysLogininforService logininforService) {
        this.logininforService = logininforService;
    }

    @GetMapping("/list")
    @PreAuthorize("@pms.hasPermission('monitor:logininfor:list')")
    public PageResult<SysLogininforVo> list(PageQuery pq,
                                             @RequestParam(required = false) String userName,
                                             @RequestParam(required = false) String ipaddr,
                                             @RequestParam(required = false) Integer status) {
        Page<SysLogininfor> page = logininforService.selectPage(pq, userName, ipaddr, status);
        return PageResult.of(
                page.getRecords().stream().map(SysLogininforVo::from).toList(),
                page.getTotalRow());
    }

    @DeleteMapping("/{infoIds}")
    @Log(value = "登录日志", businessType = BusinessType.DELETE)
    @PreAuthorize("@pms.hasPermission('monitor:logininfor:remove')")
    public Result<Void> remove(@PathVariable String infoIds) {
        logininforService.delete(parseIds(infoIds));
        return Result.ok();
    }

    @DeleteMapping("/clean")
    @Log(value = "登录日志", businessType = BusinessType.CLEAN)
    @PreAuthorize("@pms.hasPermission('monitor:logininfor:clean')")
    public Result<Void> clean() {
        logininforService.clean();
        return Result.ok();
    }

    /** 解锁（reset-fail，§8）：清登录失败计数（captcha 升级阈值归零，仅当前租户，§8） */
    @DeleteMapping("/unlock")
    @Log(value = "登录日志", businessType = BusinessType.FORCE)
    @PreAuthorize("@pms.hasPermission('monitor:logininfor:unlock')")
    public Result<Void> unlock(@RequestParam String userName) {
        logininforService.unlock(userName);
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
