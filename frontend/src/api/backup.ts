import { get, post, del, getBlob } from './request'
import type { PageQuery, PageVO, Result } from '@/types/common'
import type {
  BackupBrowseVO,
  BackupCreateDTO,
  BackupPlanSaveDTO,
  BackupPlanVO,
  BackupRecordVO
} from '@/types/system'

/** 备份记录分页查询入参 */
export interface BackupQuery extends PageQuery {
  /** 开始日期 yyyy-MM-dd */
  startDate?: string
  /** 结束日期 yyyy-MM-dd */
  endDate?: string
}

/** 备份记录分页查询 */
export function getBackupPage(params: BackupQuery) {
  return get<Result<PageVO<BackupRecordVO>>>('/api/system/backup/page', { params })
}

/** 手动备份（全量导出可能耗时，单独放宽超时） */
export function createBackup(data: BackupCreateDTO) {
  return post<Result<string>>('/api/system/backup', data, { timeout: 600000 })
}

/** 删除备份记录及物理文件 */
export function deleteBackup(id: string) {
  return del<Result<void>>(`/api/system/backup/${id}`)
}

/** 使用指定备份恢复数据库 */
export function restoreBackup(id: string) {
  return post<Result<void>>(`/api/system/backup/${id}/restore`, undefined, { timeout: 600000 })
}

/** 上传外部备份文件并恢复数据库 */
export function restoreUploadBackup(file: File) {
  const data = new FormData()
  data.append('file', file)
  return post<Result<void>>('/api/system/backup/restore/upload', data, { timeout: 600000 })
}

/** 下载备份文件 */
export function downloadBackup(id: string) {
  return getBlob(`/api/system/backup/${id}/download`, { timeout: 600000 })
}

/** 查询备份计划 */
export function getBackupPlan() {
  return get<Result<BackupPlanVO>>('/api/system/backup/plan')
}

/** 保存备份计划 */
export function saveBackupPlan(data: BackupPlanSaveDTO) {
  return post<Result<void>>('/api/system/backup/plan', data)
}

/** 浏览备份目录（path 为空时返回备份根目录） */
export function browseBackupDir(path?: string) {
  return get<Result<BackupBrowseVO>>('/api/system/backup/browse', { params: { path } })
}
