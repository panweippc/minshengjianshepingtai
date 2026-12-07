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
import java.time.LocalDateTime;

/**
 * 系统数据备份记录
 * 每条记录对应服务器备份目录下的一个 SQL 备份文件，删除记录时同步删除物理文件
 */
@Data
@TableName("t_sys_backup_record")
@Schema(description = "系统数据备份记录")
public class SysBackupRecord implements Serializable {

    /** 雪花ID超出JS安全整数范围（2^53-1），序列化为字符串，避免前端精度丢失 */
    @JsonSerialize(using = ToStringSerializer.class)
    @TableId(type = IdType.ASSIGN_ID)
    @Schema(description = "主键（雪花ID）")
    private Long id;

    @Schema(description = "备份文件名")
    private String fileName;

    @Schema(description = "备份类型：MANUAL手动备份 AUTO自动备份")
    private String backupType;

    @Schema(description = "备份文件绝对路径（服务器路径）")
    private String backupPath;

    @Schema(description = "文件大小（字节）")
    private Long fileSize;

    @Schema(description = "备份备注")
    private String remark;

    @Schema(description = "备份时间")
    private LocalDateTime backupTime;

    @Schema(description = "操作人账号")
    private String createBy;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @TableLogic
    @Schema(description = "逻辑删除")
    private Integer deleted;
}
