package com.msjs.project.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 用户历史密码（BCrypt 哈希）
 * 等保三级：新密码不得与最近 5 次使用的密码相同
 */
@Data
@TableName("t_sys_password_history")
public class SysPasswordHistory implements Serializable {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 用户ID */
    private Long userId;

    /** 历史密码哈希（BCrypt） */
    @JsonIgnore
    private String passwordHash;

    /** 记录时间 */
    private LocalDateTime createTime;
}
