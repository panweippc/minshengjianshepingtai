package com.msjs.project.vo;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.msjs.project.entity.SysMenu;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * 当前登录用户信息（含权限与可见菜单树）
 */
@Data
@Schema(description = "当前登录用户信息")
public class UserInfoVO {

    /** 雪花ID超出JS安全整数范围（2^53-1），序列化为字符串，避免前端精度丢失 */
    @JsonSerialize(using = ToStringSerializer.class)
    @Schema(description = "用户ID")
    private Long userId;

    @Schema(description = "登录账号")
    private String username;

    @Schema(description = "姓名")
    private String realName;

    @Schema(description = "所属行政区划代码")
    private String regionCode;

    @Schema(description = "所属行政区划名称")
    private String regionName;

    @Schema(description = "所属行政区划层级：1省 3区县 4乡镇 5行政村 6村民小组")
    private Integer regionLevel;

    @Schema(description = "手机号")
    private String phone;

    @Schema(description = "账号状态：1启用 0停用")
    private Integer status;

    @Schema(description = "首次创建时间")
    private LocalDateTime createTime;

    @Schema(description = "角色标识集合")
    private Set<String> roles;

    @Schema(description = "权限标识集合")
    private Set<String> perms;

    @Schema(description = "数据权限范围：1全部 2本区及以下 3仅本区")
    private Integer dataScope;

    @Schema(description = "是否需强制修改密码")
    private Boolean pwdChangeRequired;

    @Schema(description = "是否已启用动态口令双因素")
    private Boolean totpEnabled;

    @Schema(description = "可见菜单树（目录+菜单）")
    private List<SysMenu> menus;
}
