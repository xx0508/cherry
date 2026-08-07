package com.cherry.system.controller;

import com.cherry.common.core.PageQuery;
import com.cherry.common.core.PageResult;
import com.cherry.common.core.Result;
import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import com.cherry.framework.log.BusinessType;
import com.cherry.framework.log.Log;
import com.cherry.system.domain.SysConfig;
import com.cherry.system.domain.vo.SysConfigVo;
import com.cherry.system.service.SysConfigService;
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
 * 参数配置管理（§8 {@code /system/config}）。{@code @PreAuthorize} 统经 {@code @pms}（§6.1/§3.2）。
 *
 * <p>{@code sys_config} 全局共享（无 tenant_id，§5.2），仅业务可调项；密钥/infra/安全开关走 env（§10.2 边界）。
 * CRUD 不涉租户/数据范围隔离。参数缓存经 {@code refreshCache} 驱逐（{@code @CacheEvict("config")}，§4.1/§10.2）。
 */
@RestController
@RequestMapping("/system/config")
public class SysConfigController {

    private final SysConfigService configService;

    public SysConfigController(SysConfigService configService) {
        this.configService = configService;
    }

    public record ConfigBody(Long id, String configName, String configKey, String configValue, Integer configType) {}

    @GetMapping("/list")
    @PreAuthorize("@pms.hasPermission('system:config:list')")
    public PageResult<SysConfigVo> list(PageQuery pq,
                                        @RequestParam(required = false) String configName,
                                        @RequestParam(required = false) String configKey,
                                        @RequestParam(required = false) Integer configType) {
        Page<SysConfig> page = configService.selectPage(pq, configName, configKey, configType);
        return PageResult.of(
                page.getRecords().stream().map(SysConfigVo::from).toList(),
                page.getTotalRow());
    }

    @GetMapping("/{id}")
    @PreAuthorize("@pms.hasPermission('system:config:query')")
    public Result<SysConfigVo> getInfo(@PathVariable Long id) {
        SysConfig config = configService.loadById(id);
        if (config == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.config");
        }
        return Result.ok(SysConfigVo.from(config));
    }

    /** 按 config_key 取参数值（运行时业务可调项查询，§8/§10.2；走 @Cacheable("config") 缓存） */
    @GetMapping("/configKey/{configKey}")
    @PreAuthorize("@pms.hasPermission('system:config:query')")
    public Result<String> getConfigKey(@PathVariable String configKey) {
        return Result.ok(configService.selectValueByKey(configKey));
    }

    @PostMapping
    @Log(value = "参数设置", businessType = BusinessType.INSERT)
    @PreAuthorize("@pms.hasPermission('system:config:add')")
    public Result<Long> add(@RequestBody ConfigBody body) {
        SysConfig c = new SysConfig();
        c.setConfigName(body.configName());
        c.setConfigKey(body.configKey());
        c.setConfigValue(body.configValue());
        c.setConfigType(body.configType());
        return Result.ok(configService.insert(c));
    }

    @PutMapping
    @Log(value = "参数设置", businessType = BusinessType.UPDATE)
    @PreAuthorize("@pms.hasPermission('system:config:edit')")
    public Result<Void> edit(@RequestBody ConfigBody body) {
        if (body.id() == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.id-required", "entity.config");
        }
        configService.update(body.id(), body.configName(), body.configKey(), body.configValue(), body.configType());
        return Result.ok();
    }

    @DeleteMapping("/{ids}")
    @Log(value = "参数设置", businessType = BusinessType.DELETE)
    @PreAuthorize("@pms.hasPermission('system:config:remove')")
    public Result<Void> remove(@PathVariable String ids) {
        for (Long id : parseIds(ids)) {
            configService.delete(id);
        }
        return Result.ok();
    }

    /** 参数缓存刷新（§8 refreshCache；驱逐 config 命名缓存，§4.1/§10.2） */
    @PutMapping("/refreshCache")
    @Log(value = "参数设置", businessType = BusinessType.CLEAN)
    @PreAuthorize("@pms.hasPermission('system:config:refreshCache')")
    public Result<Void> refreshCache() {
        configService.refreshCache();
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
