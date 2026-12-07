package com.msjs.project.controller;

import com.msjs.project.common.BizException;
import com.msjs.project.common.PageVO;
import com.msjs.project.common.Result;
import com.msjs.project.common.annotation.OperLog;
import com.msjs.project.common.annotation.RequirePerm;
import com.msjs.project.dto.BackupCreateDTO;
import com.msjs.project.dto.BackupPlanSaveDTO;
import com.msjs.project.entity.SysBackupPlan;
import com.msjs.project.entity.SysBackupRecord;
import com.msjs.project.service.BackupService;
import com.msjs.project.vo.BackupBrowseVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

/**
 * 系统备份与恢复接口
 */
@Tag(name = "备份与恢复")
@RestController
@RequestMapping("/api/system/backup")
@RequiredArgsConstructor
public class SysBackupController {

    private final BackupService backupService;

    @Operation(summary = "备份记录分页查询")
    @RequirePerm("system:backup:list")
    @GetMapping("/page")
    public Result<PageVO<SysBackupRecord>> page(
            @Parameter(description = "页码") @RequestParam(defaultValue = "1") long pageNum,
            @Parameter(description = "每页条数") @RequestParam(defaultValue = "10") long pageSize,
            @Parameter(description = "备份开始日期") @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(description = "备份结束日期") @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return Result.ok(backupService.page(pageNum, pageSize, startDate, endDate));
    }

    @Operation(summary = "手动备份")
    @RequirePerm("system:backup:add")
    @OperLog(module = "备份与恢复", operation = "手动备份")
    @PostMapping
    public Result<Long> create(@Valid @RequestBody BackupCreateDTO dto) {
        return Result.ok(backupService.create(dto));
    }

    @Operation(summary = "删除备份")
    @RequirePerm("system:backup:delete")
    @OperLog(module = "备份与恢复", operation = "删除备份")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        backupService.delete(id);
        return Result.ok();
    }

    @Operation(summary = "恢复备份")
    @RequirePerm("system:backup:restore")
    @OperLog(module = "备份与恢复", operation = "恢复备份")
    @PostMapping("/{id}/restore")
    public Result<Void> restore(@PathVariable Long id) {
        backupService.restore(id);
        return Result.ok();
    }

    @Operation(summary = "上传外部备份文件恢复")
    @RequirePerm("system:backup:restore")
    @OperLog(module = "备份与恢复", operation = "上传外部文件恢复")
    @PostMapping(value = "/restore/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<Void> restoreUpload(@RequestParam("file") MultipartFile file) {
        backupService.restoreUpload(file);
        return Result.ok();
    }

    @Operation(summary = "下载备份文件")
    @RequirePerm("system:backup:download")
    @OperLog(module = "备份与恢复", operation = "下载备份")
    @GetMapping("/{id}/download")
    public void download(@PathVariable Long id, HttpServletResponse response) {
        Path file = backupService.getBackupFile(id);
        String fileName = file.getFileName().toString();
        response.setContentType("application/octet-stream");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''"
                + URLEncoder.encode(fileName, StandardCharsets.UTF_8));
        try {
            response.setContentLengthLong(Files.size(file));
            try (InputStream in = Files.newInputStream(file)) {
                in.transferTo(response.getOutputStream());
            }
        } catch (IOException e) {
            throw new BizException("备份文件下载失败：" + e.getMessage());
        }
    }

    @Operation(summary = "查询备份计划")
    @RequirePerm("system:backup:plan")
    @GetMapping("/plan")
    public Result<SysBackupPlan> getPlan() {
        return Result.ok(backupService.getPlan());
    }

    @Operation(summary = "保存备份计划")
    @RequirePerm("system:backup:plan")
    @OperLog(module = "备份与恢复", operation = "保存备份计划")
    @PostMapping("/plan")
    public Result<Void> savePlan(@Valid @RequestBody BackupPlanSaveDTO dto) {
        backupService.savePlan(dto);
        return Result.ok();
    }

    @Operation(summary = "浏览备份目录")
    @RequirePerm("system:backup:add")
    @GetMapping("/browse")
    public Result<BackupBrowseVO> browse(
            @Parameter(description = "目录路径，为空时浏览备份根目录") @RequestParam(required = false) String path) {
        return Result.ok(backupService.browse(path));
    }
}
