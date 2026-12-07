package com.msjs.project.config;

import com.msjs.project.service.BackupService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 备份计划定时触发器
 * 每 30 秒检查一次备份计划，到达计划时间且当天未执行时触发自动备份
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BackupScheduleTask {

    private final BackupService backupService;

    @Scheduled(initialDelay = 60_000, fixedDelay = 30_000)
    public void run() {
        try {
            backupService.executeScheduledBackup();
        } catch (Exception e) {
            log.error("备份计划定时任务执行异常", e);
        }
    }
}
