package com.msjs.project.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.msjs.project.common.BizException;
import com.msjs.project.common.Constants;
import com.msjs.project.entity.SysPasswordHistory;
import com.msjs.project.mapper.SysPasswordHistoryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 历史密码管理
 * 等保三级：新密码不得与最近 5 次使用的密码相同；仅保留最近 5 条历史记录。
 */
@Component
@RequiredArgsConstructor
public class PasswordHistoryManager {

    private final SysPasswordHistoryMapper passwordHistoryMapper;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    /** 校验新密码是否与最近 N 次历史密码重复，重复时抛出业务异常 */
    public void check(Long userId, String newPassword) {
        List<SysPasswordHistory> history = passwordHistoryMapper.selectList(
                new LambdaQueryWrapper<SysPasswordHistory>()
                        .eq(SysPasswordHistory::getUserId, userId)
                        .orderByDesc(SysPasswordHistory::getCreateTime)
                        .last("LIMIT " + Constants.PASSWORD_HISTORY_COUNT));
        for (SysPasswordHistory item : history) {
            if (passwordEncoder.matches(newPassword, item.getPasswordHash())) {
                throw new BizException("新密码不能与最近使用的密码相同");
            }
        }
    }

    /** 记录历史密码并仅保留最近 N 条 */
    public void record(Long userId, String passwordHash) {
        SysPasswordHistory history = new SysPasswordHistory();
        history.setUserId(userId);
        history.setPasswordHash(passwordHash);
        history.setCreateTime(LocalDateTime.now());
        passwordHistoryMapper.insert(history);
        List<SysPasswordHistory> all = passwordHistoryMapper.selectList(
                new LambdaQueryWrapper<SysPasswordHistory>()
                        .eq(SysPasswordHistory::getUserId, userId)
                        .orderByDesc(SysPasswordHistory::getCreateTime));
        for (int i = Constants.PASSWORD_HISTORY_COUNT; i < all.size(); i++) {
            passwordHistoryMapper.deleteById(all.get(i).getId());
        }
    }
}
