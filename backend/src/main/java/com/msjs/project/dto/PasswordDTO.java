package com.msjs.project.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 重置密码入参
 */
@Data
@Schema(description = "重置密码入参")
public class PasswordDTO {

    @Schema(description = "用户ID")
    private Long userId;

    @NotBlank(message = "新密码不能为空")
    @Size(min = 8, max = 32, message = "密码长度须为8-32位")
    @Schema(description = "新密码（须含大小写字母、数字、特殊字符中至少三类）")
    private String newPassword;
}
