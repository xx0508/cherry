package com.cherry.system.controller;

import com.cherry.common.core.PageQuery;
import com.cherry.common.core.PageResult;
import com.cherry.common.core.Result;
import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import com.cherry.framework.log.BusinessType;
import com.cherry.framework.log.Log;
import com.cherry.system.domain.SysDictType;
import com.cherry.system.domain.vo.SysDictTypeVo;
import com.cherry.system.service.SysDictService;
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
 * 字典类型管理（§8 {@code /system/dict/type}）。{@code @PreAuthorize} 统经 {@code @pms}（§6.1/§3.2）。
 *
 * <p>{@code sys_dict_type} 全局共享（无 tenant_id，§5.2），CRUD 不涉租户/数据范围隔离。字典缓存经
 * {@code refreshCache} 驱逐（{@code @CacheEvict("dict")}，§4.1/§10.2）；变更亦即时驱逐本实例。
 */
@RestController
@RequestMapping("/system/dict/type")
public class SysDictTypeController {

    private final SysDictService dictService;

    public SysDictTypeController(SysDictService dictService) {
        this.dictService = dictService;
    }

    public record DictTypeBody(Long id, String dictName, String dictType, Integer status) {}

    @GetMapping("/list")
    @PreAuthorize("@pms.hasPermission('system:dict:list')")
    public PageResult<SysDictTypeVo> list(PageQuery pq,
                                          @RequestParam(required = false) String dictName,
                                          @RequestParam(required = false) String dictType,
                                          @RequestParam(required = false) Integer status) {
        Page<SysDictType> page = dictService.selectTypePage(pq, dictName, dictType, status);
        return PageResult.of(
                page.getRecords().stream().map(SysDictTypeVo::from).toList(),
                page.getTotalRow());
    }

    @GetMapping("/{id}")
    @PreAuthorize("@pms.hasPermission('system:dict:query')")
    public Result<SysDictTypeVo> getInfo(@PathVariable Long id) {
        SysDictType type = dictService.loadTypeById(id);
        if (type == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.dict-type");
        }
        return Result.ok(SysDictTypeVo.from(type));
    }

    @PostMapping
    @Log(value = "字典管理", businessType = BusinessType.INSERT)
    @PreAuthorize("@pms.hasPermission('system:dict:add')")
    public Result<Long> add(@RequestBody DictTypeBody body) {
        SysDictType t = new SysDictType();
        t.setDictName(body.dictName());
        t.setDictType(body.dictType());
        t.setStatus(body.status());
        return Result.ok(dictService.insertType(t));
    }

    @PutMapping
    @Log(value = "字典管理", businessType = BusinessType.UPDATE)
    @PreAuthorize("@pms.hasPermission('system:dict:edit')")
    public Result<Void> edit(@RequestBody DictTypeBody body) {
        if (body.id() == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.id-required", "entity.dict-type");
        }
        dictService.updateType(body.id(), body.dictName(), body.dictType(), body.status());
        return Result.ok();
    }

    @DeleteMapping("/{ids}")
    @Log(value = "字典管理", businessType = BusinessType.DELETE)
    @PreAuthorize("@pms.hasPermission('system:dict:remove')")
    public Result<Void> remove(@PathVariable String ids) {
        for (Long id : parseIds(ids)) {
            dictService.deleteType(id);
        }
        return Result.ok();
    }

    /** 字典缓存刷新（§8 refreshCache；驱逐 dict 命名缓存，§4.1/§10.2） */
    @PutMapping("/refreshCache")
    @Log(value = "字典管理", businessType = BusinessType.CLEAN)
    @PreAuthorize("@pms.hasPermission('system:dict:refreshCache')")
    public Result<Void> refreshCache() {
        dictService.refreshCache();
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
