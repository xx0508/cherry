package com.cherry.system.controller;

import com.cherry.common.core.Result;
import com.cherry.common.core.ResultCode;
import com.cherry.common.exception.BusinessException;
import com.cherry.framework.log.BusinessType;
import com.cherry.framework.log.Log;
import com.cherry.system.domain.SysDept;
import com.cherry.system.domain.vo.SysDeptVo;
import com.cherry.system.domain.vo.TreeSelectVo;
import com.cherry.system.service.SysDeptService;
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

import java.util.List;

/**
 * 部门管理（§8 {@code /system/dept}）。{@code @PreAuthorize} 统经 {@code @pms}（§6.1/§3.2）。
 *
 * <p>**P3 查后改**（§13 P3/P4）：点操作 update/delete 经 service {@code loadById} 前置载入
 * （越权/不存在->null->404）再 {@code update/delete WHERE id}。{@code sys_dept} 按租户隔离（Flex 自动过滤）。
 * 列表返平铺（树形前端构建）。treeselect 供角色 dataScope 表单（§8）。
 */
@RestController
@RequestMapping("/system/dept")
public class SysDeptController {

    private final SysDeptService deptService;

    public SysDeptController(SysDeptService deptService) {
        this.deptService = deptService;
    }

    public record DeptBody(Long id, Long parentId, String deptName, Integer orderNum, Integer status) {}

    @GetMapping("/list")
    @PreAuthorize("@pms.hasPermission('system:dept:list')")
    public Result<List<SysDeptVo>> list(@RequestParam(required = false) String deptName,
                                        @RequestParam(required = false) Integer status) {
        return Result.ok(deptService.selectList(deptName, status).stream().map(SysDeptVo::from).toList());
    }

    @GetMapping("/{deptId}")
    @PreAuthorize("@pms.hasPermission('system:dept:query')")
    public Result<SysDeptVo> getInfo(@PathVariable Long deptId) {
        SysDept dept = deptService.loadById(deptId);
        if (dept == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "error.not-found.entity", "entity.dept");
        }
        return Result.ok(SysDeptVo.from(dept));
    }

    @PostMapping
    @Log(value = "部门管理", businessType = BusinessType.INSERT)
    @PreAuthorize("@pms.hasPermission('system:dept:add')")
    public Result<Long> add(@RequestBody DeptBody body) {
        SysDept d = new SysDept();
        d.setParentId(body.parentId());
        d.setDeptName(body.deptName());
        d.setOrderNum(body.orderNum());
        d.setStatus(body.status());
        return Result.ok(deptService.insert(d));
    }

    @PutMapping
    @Log(value = "部门管理", businessType = BusinessType.UPDATE)
    @PreAuthorize("@pms.hasPermission('system:dept:edit')")
    public Result<Void> edit(@RequestBody DeptBody body) {
        if (body.id() == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "error.id-required", "entity.dept");
        }
        deptService.update(body.id(), body.parentId(), body.deptName(), body.orderNum(), body.status());
        return Result.ok();
    }

    @DeleteMapping("/{deptId}")
    @Log(value = "部门管理", businessType = BusinessType.DELETE)
    @PreAuthorize("@pms.hasPermission('system:dept:remove')")
    public Result<Void> remove(@PathVariable Long deptId) {
        deptService.delete(deptId);
        return Result.ok();
    }

    /** treeselect：部门树（§8，供角色 dataScope 表单） */
    @GetMapping("/treeselect")
    @PreAuthorize("@pms.hasPermission('system:dept:query')")
    public Result<List<TreeSelectVo>> treeselect() {
        return Result.ok(deptService.treeselect());
    }
}
