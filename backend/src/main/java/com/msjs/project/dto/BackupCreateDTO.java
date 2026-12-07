package com.msjs.project.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 手动备份入参
 */
@Data
@Schema(description = "手动备份入参")
public class BackupCreateDTO {

    @NotBlank(message = "请选择备份保存路径")
    @Size(max = 500, message = "备份保存路径长度不能超过500个字符")
    @Schema(description = "备份保存路径（服务器路径，可选择任意可写目录）")
    private String path;

    @Size(max = 200, message = "备份备注不能超过200个字符")
    @Schema(description = "备份备注")
    private String remark;
}
