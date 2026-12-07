package com.msjs.project.service;

import com.msjs.project.common.PageVO;
import com.msjs.project.dto.BackupCreateDTO;
import com.msjs.project.dto.BackupPlanSaveDTO;
import com.msjs.project.entity.SysBackupPlan;
import com.msjs.project.entity.SysBackupRecord;
import com.msjs.project.vo.BackupBrowseVO;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;
import java.time.LocalDate;

/**
 * 系统数据备份与恢复服务
 */
public interface BackupService {

    /** 备份记录分页查询（按备份日期区间过滤） */
    PageVO<SysBackupRecord> page(long pageNum, long pageSize, LocalDate startDate, LocalDate endDate);

    /** 手动备份，返回备份记录ID */
    Long create(BackupCreateDTO dto);

    /** 删除备份记录及其物理文件 */
    void delete(Long id);

    /** 使用指定备份文件恢复数据库 */
    void restore(Long id);

    /** 使用上传的外部备份文件恢复数据库 */
    void restoreUpload(MultipartFile file);

    /** 获取备份文件路径（下载前校验记录与文件是否存在） */
    Path getBackupFile(Long id);

    /** 查询备份计划，未配置时返回默认计划 */
    SysBackupPlan getPlan();

    /** 保存备份计划（全局仅一条，存在则更新） */
    void savePlan(BackupPlanSaveDTO dto);

    /** 浏览备份根目录下的子目录 */
    BackupBrowseVO browse(String path);

    /** 备份根目录绝对路径 */
    String defaultPath();

    /** 定时任务入口：到达计划执行时间时自动备份 */
    void executeScheduledBackup();
}
