package com.cherry.system.controller;

import com.cherry.common.core.PageQuery;
import com.cherry.common.core.PageResult;
import com.cherry.common.core.Result;
import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import com.cherry.system.domain.SysDictData;
import com.cherry.system.domain.vo.SysDictDataVo;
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
 * 字典数据管理（§8 {@code /system/dict/data}）。{@code @PreAuthorize} 统经 {@code @pms}（§6.1/§3.2）。
 *
 * <p>{@code sys_dict_data} 全局共享（无 tenant_id，§5.2），CRUD 不涉租户/数据范围隔离。
 *
 * <p>{@code GET /type/{dictType}} 为参考数据查询（前端下拉用）：仅经 TokenAuthFilter 鉴权、**不挂 @PreAuthorize
 * 权限门**（参考数据供全部已认证用户消费；ArchUnit 仅检 @PreAuthorize 方法须经 @pms，未注方法不受约束），
 * 走 {@code @Cacheable("dict")} 缓存（§4.1/§10.2）。
 */
@RestController
@RequestMapping("/system/dict/data")
public class SysDictDataController {

    private final SysDictService dictService;

    public SysDictDataController(SysDictService dictService) {
        this.dictService = dictService;
    }

    public record DictDataBody(Long id, Integer dictSort, String dictLabel, String dictValue, String dictType,
                                String cssClass, String listClass, Integer isDefault, Integer status) {}

    @GetMapping("/list")
    @PreAuthorize("@pms.hasPermission('system:dict:list')")
    public PageResult<SysDictDataVo> list(PageQuery pq,
                                          @RequestParam(required = false) String dictType,
                                          @RequestParam(required = false) String dictLabel,
                                          @RequestParam(required = false) Integer status) {
        Page<SysDictData> page = dictService.selectDataPage(pq, dictType, dictLabel, status);
        return PageResult.of(
                page.getRecords().stream().map(SysDictDataVo::from).toList(),
                page.getTotalRow());
    }

    @GetMapping("/{id}")
    @PreAuthorize("@pms.hasPermission('system:dict:query')")
    public Result<SysDictDataVo> getInfo(@PathVariable Long id) {
        SysDictData data = dictService.loadDataById(id);
        if (data == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.dict-data");
        }
        return Result.ok(SysDictDataVo.from(data));
    }

    @PostMapping
    @PreAuthorize("@pms.hasPermission('system:dict:add')")
    public Result<Long> add(@RequestBody DictDataBody body) {
        SysDictData d = new SysDictData();
        applyBody(d, body);
        return Result.ok(dictService.insertData(d));
    }

    @PutMapping
    @PreAuthorize("@pms.hasPermission('system:dict:edit')")
    public Result<Void> edit(@RequestBody DictDataBody body) {
        if (body.id() == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.id-required", "entity.dict-data");
        }
        dictService.updateData(body.id(), body.dictSort(), body.dictLabel(), body.dictValue(), body.dictType(),
                body.cssClass(), body.listClass(), body.isDefault(), body.status());
        return Result.ok();
    }

    @DeleteMapping("/{ids}")
    @PreAuthorize("@pms.hasPermission('system:dict:remove')")
    public Result<Void> remove(@PathVariable String ids) {
        for (Long id : parseIds(ids)) {
            dictService.deleteData(id);
        }
        return Result.ok();
    }

    /**
     * 按 dict_type 取启用字典数据（参考数据查询、前端下拉用，§8）。仅鉴权（无 perm 门）、走缓存。
     */
    @GetMapping("/type/{dictType}")
    public Result<List<SysDictDataVo>> listByType(@PathVariable String dictType) {
        return Result.ok(dictService.selectDataByType(dictType).stream().map(SysDictDataVo::from).toList());
    }

    // ---------------- internals ----------------

    private void applyBody(SysDictData d, DictDataBody b) {
        d.setDictSort(b.dictSort());
        d.setDictLabel(b.dictLabel());
        d.setDictValue(b.dictValue());
        d.setDictType(b.dictType());
        d.setCssClass(b.cssClass());
        d.setListClass(b.listClass());
        d.setIsDefault(b.isDefault());
        d.setStatus(b.status());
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
