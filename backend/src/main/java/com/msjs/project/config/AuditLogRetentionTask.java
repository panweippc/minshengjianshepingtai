package com.msjs.project.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 审计日志留存清理
 *
 * 等保三级要求审计记录留存不少于 6 个月；本任务每天凌晨清理超过留存期的历史日志，
 * 留存天数通过 audit.log.retention-days 配置（默认 180 天，配置 0 表示永久保留）。
 * 清理动作本身写入应用日志，便于运维追溯。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuditLogRetentionTask {

    private final JdbcTemplate jdbcTemplate;

    @Value("${audit.log.retention-days:180}")
    private int retentionDays;

    @Scheduled(cron = "0 30 3 * * ?")
    public void cleanExpiredLogs() {
        if (retentionDays <= 0) {
            log.info("审计日志留存清理已禁用（retention-days={}）", retentionDays);
            return;
        }
        try {
            int deleted = jdbcTemplate.update(
                    "DELETE FROM t_sys_oper_log WHERE oper_time < DATE_SUB(NOW(), INTERVAL ? DAY)",
                    retentionDays);
            log.info("审计日志留存清理完成：删除 {} 条超过 {} 天的记录", deleted, retentionDays);
        } catch (Exception e) {
            log.error("审计日志留存清理失败", e);
        }
    }
}
