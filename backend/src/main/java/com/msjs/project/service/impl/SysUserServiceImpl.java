package com.msjs.project.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.msjs.project.common.BizException;
import com.msjs.project.common.PageVO;
import com.msjs.project.common.PasswordPolicyUtils;
import com.msjs.project.common.crypto.SensitiveDataCipher;
import com.msjs.project.common.crypto.SensitiveMaskUtils;
import com.msjs.project.dto.PasswordDTO;
import com.msjs.project.dto.UserSaveDTO;
import com.msjs.project.entity.SysUser;
import com.msjs.project.entity.SysUserRole;
import com.msjs.project.mapper.SysUserMapper;
import com.msjs.project.mapper.SysUserRoleMapper;
import com.msjs.project.service.AuthService;
import com.msjs.project.service.SysUserService;
import com.msjs.project.vo.UserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 系统用户服务实现
 * 用户保存与角色分配同事务，保证一致性，杜绝脏数据
 */
@Service
@RequiredArgsConstructor
public class SysUserServiceImpl implements SysUserService {

    private final SysUserMapper userMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final PasswordHistoryManager passwordHistoryManager;
    private final AuthService authService;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Override
    public PageVO<UserVO> page(long pageNum, long pageSize, String username, String realName) {
        Page<UserVO> page = new Page<>(pageNum, pageSize);
        PageVO<UserVO> result = PageVO.of(userMapper.selectUserPage(page,
                blankToNull(username), blankToNull(realName)));
        // 列表脱敏：手机号为个人敏感信息，列表仅展示部分字符（先解密再掩码）
        result.getRecords().forEach(u -> u.setPhone(SensitiveMaskUtils.maskPhone(
                SensitiveDataCipher.getInstance().decrypt(u.getPhone()))));
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long add(UserSaveDTO dto) {
        if (dto.getPassword() == null || dto.getPassword().isBlank()) {
            throw new BizException("新增用户时密码不能为空");
        }
        PasswordPolicyUtils.validate(dto.getPassword());
        checkUsernameUnique(dto.getUsername(), null);
        SysUser user = new SysUser();
        user.setUsername(dto.getUsername());
        String hash = passwordEncoder.encode(dto.getPassword());
        user.setPassword(hash);
        user.setRealName(dto.getRealName());
        user.setRegionCode(dto.getRegionCode());
        user.setPhone(dto.getPhone());
        user.setStatus(dto.getStatus() == null ? 1 : dto.getStatus());
        user.setRemark(dto.getRemark());
        user.setPwdUpdatedAt(LocalDateTime.now());
        // 新用户首次登录必须修改初始密码
        user.setPwdChangeRequired(1);
        userMapper.insert(user);
        passwordHistoryManager.record(user.getId(), hash);
        saveUserRoles(user.getId(), dto.getRoleIds());
        return user.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void edit(UserSaveDTO dto) {
        SysUser exist = userMapper.selectById(dto.getId());
        if (exist == null) {
            throw new BizException("用户不存在");
        }
        if ("admin".equals(exist.getUsername()) && !exist.getUsername().equals(dto.getUsername())) {
            throw new BizException("内置管理员账号不可改名");
        }
        checkUsernameUnique(dto.getUsername(), dto.getId());
        exist.setUsername(dto.getUsername());
        exist.setRealName(dto.getRealName());
        exist.setRegionCode(dto.getRegionCode());
        exist.setPhone(dto.getPhone());
        if (dto.getStatus() != null) {
            exist.setStatus(dto.getStatus());
        }
        exist.setRemark(dto.getRemark());
        // 密码留空表示不修改；修改时校验复杂度与历史密码，并强制该用户重新登录
        if (dto.getPassword() != null && !dto.getPassword().isBlank()) {
            PasswordPolicyUtils.validate(dto.getPassword());
            passwordHistoryManager.check(exist.getId(), dto.getPassword());
            String hash = passwordEncoder.encode(dto.getPassword());
            exist.setPassword(hash);
            exist.setPwdUpdatedAt(LocalDateTime.now());
            exist.setPwdChangeRequired(1);
            passwordHistoryManager.record(exist.getId(), hash);
            authService.evictUserTokens(exist.getId());
        }
        // 停用账号时立即下线该用户全部会话
        if (dto.getStatus() != null && dto.getStatus() == 0) {
            authService.evictUserTokens(exist.getId());
        }
        userMapper.updateById(exist);
        saveUserRoles(exist.getId(), dto.getRoleIds());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        SysUser exist = userMapper.selectById(id);
        if (exist == null) {
            throw new BizException("用户不存在");
        }
        if ("admin".equals(exist.getUsername())) {
            throw new BizException("内置管理员账号不可删除");
        }
        userMapper.deleteById(id);
        userRoleMapper.delete(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, id));
        // 删除后立即下线该用户全部会话
        authService.evictUserTokens(id);
    }

    @Override
    public void resetPassword(PasswordDTO dto) {
        SysUser exist = userMapper.selectById(dto.getUserId());
        if (exist == null) {
            throw new BizException("用户不存在");
        }
        PasswordPolicyUtils.validate(dto.getNewPassword());
        passwordHistoryManager.check(exist.getId(), dto.getNewPassword());
        String hash = passwordEncoder.encode(dto.getNewPassword());
        userMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, exist.getId())
                .set(SysUser::getPassword, hash)
                .set(SysUser::getPwdUpdatedAt, LocalDateTime.now())
                // 重置后强制下次登录修改密码
                .set(SysUser::getPwdChangeRequired, 1));
        passwordHistoryManager.record(exist.getId(), hash);
        // 重置密码后强制该用户全部会话下线
        authService.evictUserTokens(exist.getId());
    }

    @Override
    public List<Long> roleIds(Long userId) {
        return userRoleMapper.selectList(new LambdaQueryWrapper<SysUserRole>()
                        .eq(SysUserRole::getUserId, userId))
                .stream().map(SysUserRole::getRoleId).collect(Collectors.toList());
    }

    /** 重建用户-角色关联 */
    private void saveUserRoles(Long userId, List<Long> roleIds) {
        userRoleMapper.delete(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, userId));
        if (roleIds == null || roleIds.isEmpty()) {
            return;
        }
        for (Long roleId : roleIds) {
            SysUserRole ur = new SysUserRole();
            ur.setUserId(userId);
            ur.setRoleId(roleId);
            userRoleMapper.insert(ur);
        }
    }

    private void checkUsernameUnique(String username, Long excludeId) {
        Long count = userMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username)
                .ne(excludeId != null, SysUser::getId, excludeId));
        if (count != null && count > 0) {
            throw new BizException("登录账号已存在：" + username);
        }
    }

    private String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s;
    }
}
