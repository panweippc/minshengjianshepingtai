import { get } from './request'
import type { PageQuery, PageVO, Result } from '@/types/common'
import type { OperLogVO } from '@/types/system'

/** 操作日志分页查询（审计记录仅可查询，不提供删除/清空接口） */
export function getLogPage(params: PageQuery & { username?: string; module?: string; method?: string }) {
  return get<Result<PageVO<OperLogVO>>>('/api/system/log/page', { params })
}
