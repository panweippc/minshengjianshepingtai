package com.msjs.project.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/**
 * 备份计划保存入参
 */
@Data
@Schema(description = "备份计划保存入参")
public class BackupPlanSaveDTO {

    @NotNull(message = "请选择计划开始日期")
    @Schema(description = "计划开始日期")
    private LocalDate startDate;

    @NotNull(message = "请输入执行频率")
    @Min(value = 1, message = "执行频率不能小于1天")
    @Max(value = 365, message = "执行频率不能大于365天")
    @Schema(description = "执行频率（天）")
    private Integer frequencyDays;

    @NotBlank(message = "请选择备份时间")
    @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$", message = "备份时间格式应为HH:mm")
    @Schema(description = "备份时间（HH:mm）")
    private String backupTime;

    @NotBlank(message = "请选择备份路径")
    @Size(max = 500, message = "备份路径长度不能超过500个字符")
    @Schema(description = "备份路径（服务器路径，可选择任意可写目录）")
    private String backupPath;

    @NotNull(message = "请选择是否停止执行计划")
    @Schema(description = "是否停止执行：0否 1是")
    private Integer stopped;
}
