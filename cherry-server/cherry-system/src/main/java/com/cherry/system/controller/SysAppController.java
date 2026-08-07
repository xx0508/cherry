package com.cherry.system.controller;

import com.cherry.common.core.PageQuery;
import com.cherry.common.core.PageResult;
import com.cherry.common.core.Result;
import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import com.cherry.framework.log.BusinessType;
import com.cherry.framework.log.Log;
import com.cherry.system.domain.SysApi;
import com.cherry.system.domain.SysApp;
import com.cherry.system.domain.vo.AppCreatedVo;
import com.cherry.system.domain.vo.SysApiVo;
import com.cherry.system.domain.vo.SysAppVo;
import com.cherry.system.service.SysAppService;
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
 * 开放接口应用管理（§8 {@code /system/app}）。{@code @PreAuthorize} 统经 {@code @pms}（§6.1）。
 *
 * <p>{@code sys_app} 按租户隔离；超管跨租户可见、body {@code tenantId} 显式置（§5.1）。
 * **app_secret 安全**（§6.4）：仅 POST 创建 / PUT resetSecret 一次性回显明文（{@link AppCreatedVo}），
 * 列表/详情永不含密文/明文；app_key 为非密标识、列表可查。
 */
@RestController
@RequestMapping("/system/app")
public class SysAppController {

    private final SysAppService appService;

    public SysAppController(SysAppService appService) {
        this.appService = appService;
    }

    /** 新增/编辑 body（无 appKey/appSecret--密钥系统生成、各走子操作） */
    public record AppBody(Long id, Long tenantId, String appName, Integer status,
                          Integer rateQps, Long rateDay) {}

    /** 授权矩阵 body（全量替换） */
    public record AuthBody(Long appId, List<Long> apiIds) {}

    @GetMapping("/list")
    @PreAuthorize("@pms.hasPermission('system:app:list')")
    public PageResult<SysAppVo> list(PageQuery pq,
                                     @RequestParam(required = false) String appName,
                                     @RequestParam(required = false) Integer status) {
        Page<SysApp> page = appService.selectPage(pq, appName, status);
        return PageResult.of(
                page.getRecords().stream().map(SysAppVo::from).toList(),
                page.getTotalRow());
    }

    @GetMapping("/{id}")
    @PreAuthorize("@pms.hasPermission('system:app:query')")
    public Result<SysAppVo> getInfo(@PathVariable Long id) {
        SysApp app = appService.loadById(id);
        if (app == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.app");
        }
        return Result.ok(SysAppVo.from(app));
    }

    /** 新增：生成 app_key + app_secret 明文（仅此回显一次，§6.4） */
    @PostMapping
    @Log(value = "应用管理", businessType = BusinessType.INSERT)
    @PreAuthorize("@pms.hasPermission('system:app:add')")
    public Result<AppCreatedVo> add(@RequestBody AppBody body) {
        AppCreatedVo created = appService.insert(body.tenantId(), body.appName(),
                body.rateQps(), body.rateDay());
        return Result.ok(created);
    }

    @PutMapping
    @Log(value = "应用管理", businessType = BusinessType.UPDATE)
    @PreAuthorize("@pms.hasPermission('system:app:edit')")
    public Result<Void> edit(@RequestBody AppBody body) {
        if (body.id() == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.id-required", "entity.app");
        }
        appService.update(body.id(), body.appName(), body.status(), body.rateQps(), body.rateDay());
        return Result.ok();
    }

    @DeleteMapping("/{ids}")
    @Log(value = "应用管理", businessType = BusinessType.DELETE)
    @PreAuthorize("@pms.hasPermission('system:app:remove')")
    public Result<Void> remove(@PathVariable String ids) {
        for (Long id : parseIds(ids)) {
            appService.delete(id);
        }
        return Result.ok();
    }

    /** 重置 app_secret（明文仅此回显一次，§6.4） */
    @PutMapping("/resetSecret/{id}")
    @Log(value = "应用管理", businessType = BusinessType.UPDATE)
    @PreAuthorize("@pms.hasPermission('system:app:resetSecret')")
    public Result<AppCreatedVo> resetSecret(@PathVariable Long id) {
        return Result.ok(appService.resetSecret(id));
    }

    /** 开放接口目录（授权矩阵勾选用，全局共享 sys_api） */
    @GetMapping("/apiCatalog")
    @PreAuthorize("@pms.hasPermission('system:app:query')")
    public Result<List<SysApiVo>> apiCatalog() {
        List<SysApi> apis = appService.listApis();
        return Result.ok(apis.stream().map(SysApiVo::from).toList());
    }

    /** 取应用已授权 api_id 集 */
    @GetMapping("/auth/{appId}")
    @PreAuthorize("@pms.hasPermission('system:app:query')")
    public Result<List<Long>> getAuth(@PathVariable Long appId) {
        return Result.ok(appService.loadAuthApiIds(appId));
    }

    /** 全量替换应用授权矩阵（§8） */
    @PutMapping("/auth")
    @Log(value = "应用管理", businessType = BusinessType.GRANT)
    @PreAuthorize("@pms.hasPermission('system:app:auth')")
    public Result<Void> assignAuth(@RequestBody AuthBody body) {
        if (body.appId() == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.id-required", "entity.app");
        }
        appService.assignAuth(body.appId(), body.apiIds());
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
