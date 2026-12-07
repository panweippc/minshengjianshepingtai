package com.msjs.project.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * TOTP 绑定信息（仅用于绑定过程展示，不包含任何登录凭据）
 */
@Data
@Schema(description = "TOTP 绑定信息")
public class TotpSetupVO {

    @Schema(description = "Base32 密钥（手动录入认证器）")
    private String secret;

    @Schema(description = "otpauth 协议地址（认证器扫码）")
    private String otpauthUrl;
}
