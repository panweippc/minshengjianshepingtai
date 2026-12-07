package com.msjs.project.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.msjs.project.common.crypto.SensitiveStringTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 系统用户
 */
@Data
@TableName("t_sys_user")
@Schema(description = "系统用户")
public class SysUser implements Serializable {

    /** 雪花ID超出JS安全整数范围（2^53-1），序列化为字符串，避免前端精度丢失 */
    @JsonSerialize(using = ToStringSerializer.class)
    @TableId(type = IdType.ASSIGN_ID)
    @Schema(description = "主键（雪花ID）")
    private Long id;

    @Schema(description = "登录账号")
    private String username;

    /** 密码永不返回前端 */
    @JsonIgnore
    @Schema(description = "密码（BCrypt）")
    private String password;

    @Schema(description = "姓名")
    private String realName;

    @Schema(description = "所属行政区划代码")
    private String regionCode;

    @Schema(description = "手机号（AES-256-GCM 加密存储，返回前需脱敏）")
    @TableField(typeHandler = SensitiveStringTypeHandler.class)
    private String phone;

    @Schema(description = "状态：1启用 0停用")
    private Integer status;

    /** 密码最近修改时间（用于 90 天有效期校验） */
    @Schema(description = "密码最近修改时间")
    private LocalDateTime pwdUpdatedAt;

    /** 是否强制下次登录修改密码：1是 0否 */
    @Schema(description = "是否强制修改密码：1是 0否")
    private Integer pwdChangeRequired;

    /** TOTP 动态口令密钥（敏感信息，永不返回前端） */
    @JsonIgnore
    @Schema(description = "TOTP 密钥（Base32）")
    private String totpSecret;

    /** 是否启用 TOTP 动态口令：1启用 0未启用 */
    @Schema(description = "是否启用动态口令：1是 0否")
    private Integer totpEnabled;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    @JsonIgnore
    @TableLogic
    @Schema(description = "逻辑删除")
    private Integer deleted;
}
