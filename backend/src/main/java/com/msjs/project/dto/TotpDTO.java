package com.msjs.project.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * TOTP 动态口令操作入参
 */
@Data
@Schema(description = "动态口令操作入参")
public class TotpDTO {

    @Schema(description = "6 位动态口令")
    private String code;

    @Schema(description = "登录密码（关闭双因素时必填）")
    private String password;
}
