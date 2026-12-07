package com.msjs.project.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.msjs.project.common.PasswordPolicyUtils;
import com.msjs.project.entity.SysUser;
import com.msjs.project.entity.SysUserRole;
import com.msjs.project.mapper.SysUserMapper;
import com.msjs.project.mapper.SysUserRoleMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 内置数据初始化
 *
 * 安全约束：
 * 1. 禁止硬编码默认口令；初始密码优先取环境变量 APP_INIT_ADMIN_PASSWORD，
 *    未配置时生成满足复杂度策略的随机密码并在启动日志中提示一次；
 * 2. 初始管理员首次登录强制修改密码（pwd_change_required=1）；
 * 3. 已存在 admin 时不做任何密码变更，避免覆盖生产已修改的口令。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitRunner implements ApplicationRunner {

    /** 内置超级管理员角色ID（与 V1 初始化脚本一致） */
    private static final long ADMIN_ROLE_ID = 1001L;

    private final SysUserMapper userMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    /** 初始管理员密码（生产通过环境变量注入，禁止硬编码） */
    @Value("${app.security.init-admin-password:}")
    private String initAdminPassword;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        Long count = userMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, "admin"));
        if (count != null && count > 0) {
            return;
        }
        boolean generated = initAdminPassword == null || initAdminPassword.isBlank();
        String password = generated ? PasswordPolicyUtils.generateRandomPassword() : initAdminPassword;
        PasswordPolicyUtils.validate(password);

        SysUser admin = new SysUser();
        admin.setUsername("admin");
        admin.setPassword(passwordEncoder.encode(password));
        admin.setRealName("系统管理员");
        admin.setRegionCode(null);
        admin.setStatus(1);
        admin.setPwdUpdatedAt(LocalDateTime.now());
        admin.setPwdChangeRequired(1);
        admin.setRemark("内置管理员，首次登录后请修改密码");
        userMapper.insert(admin);

        SysUserRole ur = new SysUserRole();
        ur.setUserId(admin.getId());
        ur.setRoleId(ADMIN_ROLE_ID);
        userRoleMapper.insert(ur);
        if (generated) {
            log.warn("内置管理员 admin 初始化完成，随机初始密码：{}（仅本次启动输出，请立即登录并修改）", password);
        } else {
            log.info("内置管理员 admin 初始化完成，已使用配置的初始密码，首次登录需修改");
        }
    }
}
