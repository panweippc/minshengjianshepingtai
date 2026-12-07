package com.msjs.project.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 系统备份计划（全局仅保留一条有效配置）
 * 执行规则：从计划开始日期起，每隔 N 天的指定时间执行一次自动备份
 */
@Data
@TableName("t_sys_backup_plan")
@Schema(description = "系统备份计划")
public class SysBackupPlan implements Serializable {

    @JsonSerialize(using = ToStringSerializer.class)
    @TableId(type = IdType.ASSIGN_ID)
    @Schema(description = "主键（雪花ID）")
    private Long id;

    @Schema(description = "计划开始日期")
    private LocalDate startDate;

    @Schema(description = "执行频率（天）")
    private Integer frequencyDays;

    @Schema(description = "备份时间（HH:mm）")
    private String backupTime;

    @Schema(description = "备份保存路径（服务器路径）")
    private String backupPath;

    @Schema(description = "是否停止执行：0否 1是")
    private Integer stopped;

    @Schema(description = "最近一次自动执行时间")
    private LocalDateTime lastExecuteTime;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    @TableLogic
    @Schema(description = "逻辑删除")
    private Integer deleted;
}
