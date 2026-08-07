package com.cherry.system.controller;

import com.cherry.common.core.PageQuery;
import com.cherry.common.core.PageResult;
import com.cherry.common.core.Result;
import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import com.cherry.framework.log.BusinessType;
import com.cherry.framework.log.Log;
import com.cherry.system.domain.SysTenant;
import com.cherry.system.domain.vo.SysTenantVo;
import com.cherry.system.service.SysTenantService;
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

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/**
 * 租户管理 + onboarding（§8 {@code /system/tenant}）。{@code @PreAuthorize} 统经 {@code @pms}（§6.1/§3.2）。
 *
 * <p>{@code sys_tenant} 全局共享（无 tenant_id，§5.2）；超管跨租户见全量（{@code sys_tenant} 无 tenant 过滤，§6.2）。
 * {@code POST /system/tenant} = onboarding（§5.3）：事务内建租户 + 初始 admin + 租户管理员角色 + 菜单分配。
 */
@RestController
@RequestMapping("/system/tenant")
public class SysTenantController {

    private final SysTenantService tenantService;

    public SysTenantController(SysTenantService tenantService) {
        this.tenantService = tenantService;
    }

    /**
     * 租户创建/编辑体（onboarding，§5.3）。{@code adminPassword} 为初始管理员密码（super-admin 显式提供、
     * 不硬编码默认，§10.2 零硬编码密钥；仅 add 用、edit 忽略）；{@code expireTime} ISO-8601 UTC。
     */
    public record TenantBody(Long id, String tenantCode, String tenantName, Integer status, String contact,
                             String domain, Instant expireTime, String adminPassword) {}

    @GetMapping("/list")
    @PreAuthorize("@pms.hasPermission('system:tenant:list')")
    public PageResult<SysTenantVo> list(PageQuery pq,
                                        @RequestParam(required = false) String tenantCode,
                                        @RequestParam(required = false) String tenantName,
                                        @RequestParam(required = false) Integer status) {
        Page<SysTenant> page = tenantService.selectPage(pq, tenantCode, tenantName, status);
        return PageResult.of(
                page.getRecords().stream().map(SysTenantVo::from).toList(),
                page.getTotalRow());
    }

    @GetMapping("/{id}")
    @PreAuthorize("@pms.hasPermission('system:tenant:query')")
    public Result<SysTenantVo> getInfo(@PathVariable Long id) {
        SysTenant tenant = tenantService.loadById(id);
        if (tenant == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.tenant");
        }
        return Result.ok(SysTenantVo.from(tenant));
    }

    /** onboarding（§5.3）：建租户 + 初始 admin + 租户管理员角色 + 菜单分配 */
    @PostMapping
    @Log(value = "租户管理", businessType = BusinessType.INSERT)
    @PreAuthorize("@pms.hasPermission('system:tenant:add')")
    public Result<Long> add(@RequestBody TenantBody body) {
        SysTenant t = new SysTenant();
        t.setTenantCode(body.tenantCode());
        t.setTenantName(body.tenantName());
        t.setStatus(body.status());
        t.setContact(body.contact());
        t.setDomain(body.domain());
        t.setExpireTime(body.expireTime());
        return Result.ok(tenantService.onboard(t, body.adminPassword()));
    }

    @PutMapping
    @Log(value = "租户管理", businessType = BusinessType.UPDATE)
    @PreAuthorize("@pms.hasPermission('system:tenant:edit')")
    public Result<Void> edit(@RequestBody TenantBody body) {
        if (body.id() == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.id-required", "entity.tenant");
        }
        tenantService.update(body.id(), body.tenantName(), body.status(), body.contact(), body.domain(), body.expireTime());
        return Result.ok();
    }

    @DeleteMapping("/{ids}")
    @Log(value = "租户管理", businessType = BusinessType.DELETE)
    @PreAuthorize("@pms.hasPermission('system:tenant:remove')")
    public Result<Void> remove(@PathVariable String ids) {
        tenantService.delete(parseIds(ids));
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
