package com.msjs.project.controller;

import com.msjs.project.common.PageVO;
import com.msjs.project.common.Result;
import com.msjs.project.common.annotation.RequirePerm;
import com.msjs.project.entity.SysOperLog;
import com.msjs.project.service.SysOperLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 操作日志接口（仅查阅、追溯）
 *
 * 等保三级要求：审计记录应受到保护，避免未预期的删除、修改或覆盖。
 * 因此不提供任何删除/清空接口；历史日志按留存策略（默认 180 天）由后台任务统一清理。
 */
@Tag(name = "操作日志")
@RestController
@RequestMapping("/api/system/log")
@RequiredArgsConstructor
public class SysOperLogController {

    private final SysOperLogService operLogService;

    @Operation(summary = "日志分页查询")
    @RequirePerm("system:log:list")
    @GetMapping("/page")
    public Result<PageVO<SysOperLog>> page(
            @Parameter(description = "页码") @RequestParam(defaultValue = "1") long pageNum,
            @Parameter(description = "每页条数") @RequestParam(defaultValue = "10") long pageSize,
            @Parameter(description = "操作人账号") @RequestParam(required = false) String username,
            @Parameter(description = "所属模块") @RequestParam(required = false) String module,
            @Parameter(description = "HTTP请求方式（GET查询/POST新增/PUT修改/DELETE删除）") @RequestParam(required = false) String method) {
        return Result.ok(operLogService.page(pageNum, pageSize, username, module, method));
    }
}
