<template>
  <div class="backup-page">
    <el-card shadow="never" class="backup-card">
      <!-- 工具栏：左侧备份日期筛选，右侧操作按钮 -->
      <div class="toolbar">
        <div class="toolbar-left">
          <span class="filter-label">备份日期</span>
          <el-date-picker
            v-model="dateRange"
            type="daterange"
            range-separator="至"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            value-format="YYYY-MM-DD"
            class="date-range"
            @change="handleQuery"
          />
        </div>
        <div class="toolbar-right">
          <el-button type="primary" plain icon="Search" @click="handleQuery">查询</el-button>
          <el-button plain icon="RefreshLeft" @click="resetQuery">重置</el-button>
          <el-button v-if="store.hasPerm('system:backup:add')" type="primary" icon="Download" @click="openBackupDialog">备份</el-button>
          <el-button v-if="store.hasPerm('system:backup:plan')" type="warning" icon="Calendar" @click="openPlanDialog">备份计划</el-button>
          <el-button v-if="store.hasPerm('system:backup:restore')" type="danger" icon="RefreshRight" @click="openRestoreDialog">恢复</el-button>
        </div>
      </div>

      <!-- 备份记录列表 -->
      <el-table v-loading="loading" :data="tableData" border class="backup-table">
        <el-table-column type="index" label="ID" width="80" align="center" :index="indexMethod" />
        <el-table-column prop="fileName" label="备份文件名" min-width="280">
          <template #default="{ row }">
            <span class="file-name">{{ row.fileName }}</span>
          </template>
        </el-table-column>
        <el-table-column label="类型" width="120" align="center">
          <template #default="{ row }">
            <el-tag :type="row.backupType === 'AUTO' ? 'success' : 'primary'" effect="light" size="small">
              {{ row.backupType === 'AUTO' ? '自动备份' : '手动备份' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="backupTime" label="备份时间" width="190" align="center" />
        <el-table-column label="文件大小" width="140" align="center">
          <template #default="{ row }">{{ formatSize(row.fileSize) }}</template>
        </el-table-column>
        <el-table-column label="备注" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ row.remark || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="160" align="center" fixed="right">
          <template #default="{ row }">
            <el-button v-if="store.hasPerm('system:backup:download')" link type="primary" @click="handleDownload(row)">下载</el-button>
            <el-button v-if="store.hasPerm('system:backup:delete')" link type="danger" @click="handleDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        v-model:current-page="query.pageNum"
        v-model:page-size="query.pageSize"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next, jumper"
        class="pagination"
        @size-change="handleQuery"
        @current-change="loadData"
      />
    </el-card>

    <!-- 备份弹窗 -->
    <el-dialog
      v-model="backupDialogVisible"
      title="备份"
      width="620px"
      class="backup-dialog"
      destroy-on-close
    >
      <el-form label-position="top">
        <el-form-item label="备份保存路径（服务器路径）" required>
          <div class="path-row">
            <el-input v-model="backupForm.path" placeholder="请输入备份保存路径" />
            <el-button class="browse-btn" @click="openBrowse('backup')">浏览...</el-button>
          </div>
        </el-form-item>
        <el-form-item label="备份备注">
          <el-input
            v-model="backupForm.remark"
            type="textarea"
            :rows="5"
            maxlength="200"
            show-word-limit
            placeholder="请输入备份备注"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="backupDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="backupLoading" @click="handleBackup">确认备份</el-button>
      </template>
    </el-dialog>

    <!-- 备份计划弹窗 -->
    <el-dialog
      v-model="planDialogVisible"
      title="备份计划"
      width="640px"
      class="backup-dialog"
      destroy-on-close
    >
      <el-form label-position="top">
        <el-form-item label="计划开始日期" required>
          <el-date-picker
            v-model="planForm.startDate"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="选择计划开始日期"
            class="full-width"
          />
        </el-form-item>
        <el-row :gutter="20">
          <el-col :span="12">
            <el-form-item label="执行频率" required>
              <div class="frequency-row">
                <el-input-number v-model="planForm.frequencyDays" :min="1" :max="365" />
                <span class="frequency-text">天备份一次</span>
              </div>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="备份时间" required>
              <el-time-picker
                v-model="planForm.backupTime"
                format="HH:mm"
                value-format="HH:mm"
                placeholder="选择备份时间"
                class="full-width"
              />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="备份路径（服务器路径）" required>
          <div class="path-row">
            <el-input v-model="planForm.backupPath" placeholder="请输入备份路径" />
            <el-button class="browse-btn" @click="openBrowse('plan')">浏览...</el-button>
          </div>
        </el-form-item>
        <el-checkbox v-model="planForm.stopped" class="stop-checkbox">
          停止执行计划（勾选后停止备份计划）
        </el-checkbox>
      </el-form>
      <template #footer>
        <el-button @click="planDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="planLoading" @click="handleSavePlan">保存</el-button>
      </template>
    </el-dialog>

    <!-- 服务器目录浏览弹窗 -->
    <el-dialog v-model="browseVisible" title="选择备份目录" width="620px" class="backup-dialog">
      <div class="browse-current">
        <span class="browse-current-label">当前目录：</span>
        <span class="browse-current-path">{{ browseData.currentPath }}</span>
      </div>
      <div class="browse-body">
        <div v-if="browseData.roots?.length" class="browse-drives">
          <div class="browse-drives-title">磁盘</div>
          <div
            v-for="root in browseData.roots"
            :key="root"
            class="browse-drive-item"
            :class="{ 'is-active': browseData.currentPath === root }"
            @click="loadBrowse(root)"
          >
            <el-icon><Coin /></el-icon>
            <span>{{ root }}</span>
          </div>
        </div>
        <div class="browse-main">
          <div class="browse-toolbar">
            <el-button link type="primary" icon="ArrowUp" :disabled="!browseData.parentPath" @click="loadBrowse(browseData.parentPath)">
              上一级
            </el-button>
          </div>
          <div v-loading="browseLoading" class="browse-list">
            <div
              v-for="dir in browseData.dirs"
              :key="dir.path"
              class="browse-item"
              :title="dir.path"
              @click="loadBrowse(dir.path)"
            >
              <el-icon class="browse-icon"><FolderOpened /></el-icon>
              <span class="browse-name">{{ dir.name }}</span>
            </div>
            <el-empty v-if="!browseData.dirs.length" description="暂无子目录" :image-size="60" />
          </div>
        </div>
      </div>
      <template #footer>
        <el-button @click="browseVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmBrowse">选择此目录</el-button>
      </template>
    </el-dialog>

    <!-- 数据恢复弹窗 -->
    <el-dialog v-model="restoreVisible" title="数据恢复" width="760px" class="backup-dialog">
      <el-alert
        type="info"
        show-icon
        :closable="false"
        title="提醒：恢复操作将覆盖当前全部业务数据，请先确认！"
        class="restore-alert"
      />
      <el-tabs v-model="restoreTab" class="restore-tabs">
        <el-tab-pane label="从备份列表恢复" name="list">
          <div class="restore-label">请在下方选择一个备份记录作为恢复源：</div>
          <el-select
            v-model="restoreId"
            filterable
            clearable
            placeholder="选择备份记录"
            class="restore-select"
            :loading="restoreLoading"
          >
            <el-option
              v-for="item in restoreList"
              :key="item.id"
              :label="`${item.fileName}（${item.backupTime}）`"
              :value="item.id"
            />
          </el-select>
        </el-tab-pane>
        <el-tab-pane label="上传外部备份文件" name="upload">
          <el-upload
            drag
            action="#"
            :auto-upload="false"
            :show-file-list="false"
            accept=".bak,.sql"
            :on-change="handleFileChange"
            class="restore-upload"
          >
            <el-icon class="upload-icon"><UploadFilled /></el-icon>
            <div class="upload-text">将 .bak 文件拖到此处，或<em>点击选择文件</em></div>
          </el-upload>
          <div class="upload-hint">仅支持本系统导出的 .bak 备份文件</div>
          <div v-if="restoreFile" class="upload-selected">已选择：{{ restoreFile.name }}</div>
        </el-tab-pane>
      </el-tabs>
      <div class="restore-steps">
        <div class="restore-steps-title">恢复操作将执行以下步骤：</div>
        <ol>
          <li>强制终止所有正在访问数据库的连接</li>
          <li>从备份文件覆盖还原数据库全部数据</li>
          <li>恢复期间系统将短暂不可用（通常 10~60 秒）</li>
        </ol>
      </div>
      <template #footer>
        <el-button @click="restoreVisible = false">取消</el-button>
        <el-button type="primary" :disabled="!canRestore" :loading="restoreSaving" @click="handleRestore">
          确认恢复
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { UploadFile } from 'element-plus'
import {
  browseBackupDir,
  createBackup,
  deleteBackup,
  downloadBackup,
  getBackupPage,
  getBackupPlan,
  restoreBackup,
  restoreUploadBackup,
  saveBackupPlan
} from '@/api/backup'
import type { BackupBrowseVO, BackupRecordVO } from '@/types/system'
import type { PageQuery } from '@/types/common'
import { useUserStore } from '@/stores/user'

const store = useUserStore()

/** 列表查询条件 */
const query = reactive<PageQuery & { startDate?: string; endDate?: string }>({
  pageNum: 1,
  pageSize: 10
})
/** 备份日期区间 */
const dateRange = ref<[string, string] | null>(null)
const total = ref(0)
const tableData = ref<BackupRecordVO[]>([])
const loading = ref(false)
/** 备份根目录，作为弹窗默认路径 */
const defaultBackupPath = ref('')

/** 序号按分页连续递增 */
const indexMethod = (index: number) => (query.pageNum - 1) * query.pageSize + index + 1

/** 字节数格式化为 B/KB/MB/GB */
const formatSize = (bytes?: number) => {
  if (bytes == null) return '-'
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(2)} KB`
  if (bytes < 1024 * 1024 * 1024) return `${(bytes / 1024 / 1024).toFixed(2)} MB`
  return `${(bytes / 1024 / 1024 / 1024).toFixed(2)} GB`
}

const loadData = async () => {
  loading.value = true
  try {
    const res = await getBackupPage({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      startDate: dateRange.value?.[0],
      endDate: dateRange.value?.[1]
    })
    tableData.value = res.data.records
    total.value = res.data.total
  } finally {
    loading.value = false
  }
}

const handleQuery = () => {
  query.pageNum = 1
  loadData()
}

const resetQuery = () => {
  dateRange.value = null
  handleQuery()
}

/** 加载备份根目录，弹窗默认填充 */
const loadDefaultPath = async () => {
  try {
    const res = await browseBackupDir()
    defaultBackupPath.value = res.data.defaultPath
  } catch {
    // 目录接口异常时不阻塞页面，弹窗内可手动输入
  }
}

/* ============ 备份 ============ */
const backupDialogVisible = ref(false)
const backupLoading = ref(false)
const backupForm = reactive({ path: '', remark: '' })

const openBackupDialog = () => {
  backupForm.path = backupForm.path || defaultBackupPath.value
  backupForm.remark = ''
  backupDialogVisible.value = true
}

const handleBackup = async () => {
  if (!backupForm.path.trim()) {
    ElMessage.warning('请输入备份保存路径')
    return
  }
  backupLoading.value = true
  try {
    await createBackup({ path: backupForm.path.trim(), remark: backupForm.remark.trim() || undefined })
    ElMessage.success('备份成功')
    backupDialogVisible.value = false
    await loadData()
  } finally {
    backupLoading.value = false
  }
}

/* ============ 删除 / 下载 ============ */
const handleDelete = (row: BackupRecordVO) => {
  ElMessageBox.confirm(`确认删除备份「${row.fileName}」？删除后文件不可恢复。`, '提示', {
    type: 'warning'
  }).then(async () => {
    await deleteBackup(row.id)
    ElMessage.success('删除成功')
    await loadData()
  })
}

const handleDownload = async (row: BackupRecordVO) => {
  const blob = await downloadBackup(row.id)
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = row.fileName
  link.click()
  URL.revokeObjectURL(url)
}

/* ============ 备份计划 ============ */
const planDialogVisible = ref(false)
const planLoading = ref(false)
const planForm = reactive({
  startDate: '',
  frequencyDays: 1,
  backupTime: '01:00',
  backupPath: '',
  stopped: false
})

const openPlanDialog = async () => {
  const res = await getBackupPlan()
  const plan = res.data
  planForm.startDate = plan.startDate || ''
  planForm.frequencyDays = plan.frequencyDays ?? 1
  planForm.backupTime = plan.backupTime || '01:00'
  planForm.backupPath = plan.backupPath || defaultBackupPath.value
  planForm.stopped = plan.stopped === 1
  planDialogVisible.value = true
}

const handleSavePlan = async () => {
  if (!planForm.startDate) {
    ElMessage.warning('请选择计划开始日期')
    return
  }
  if (!planForm.frequencyDays || planForm.frequencyDays < 1) {
    ElMessage.warning('请输入正确的执行频率')
    return
  }
  if (!planForm.backupTime) {
    ElMessage.warning('请选择备份时间')
    return
  }
  if (!planForm.backupPath.trim()) {
    ElMessage.warning('请输入备份路径')
    return
  }
  planLoading.value = true
  try {
    await saveBackupPlan({
      startDate: planForm.startDate,
      frequencyDays: planForm.frequencyDays,
      backupTime: planForm.backupTime,
      backupPath: planForm.backupPath.trim(),
      stopped: planForm.stopped ? 1 : 0
    })
    ElMessage.success('备份计划已保存')
    planDialogVisible.value = false
  } finally {
    planLoading.value = false
  }
}

/* ============ 目录浏览 ============ */
type BrowseTarget = 'backup' | 'plan'

const browseVisible = ref(false)
const browseLoading = ref(false)
const browseTarget = ref<BrowseTarget>('backup')
const browseData = reactive<BackupBrowseVO>({
  currentPath: '',
  parentPath: undefined,
  defaultPath: '',
  dirs: [],
  roots: []
})

const openBrowse = async (target: BrowseTarget) => {
  browseTarget.value = target
  browseVisible.value = true
  // 优先从当前已填写的路径开始浏览，路径不存在时回退到默认备份根目录
  const initialPath = target === 'backup' ? backupForm.path : planForm.backupPath
  if (initialPath) {
    try {
      await loadBrowse(initialPath)
      return
    } catch {
      // 忽略异常，继续回退到默认目录
    }
  }
  await loadBrowse()
}

const loadBrowse = async (path?: string) => {
  browseLoading.value = true
  try {
    const res = await browseBackupDir(path)
    Object.assign(browseData, res.data)
  } finally {
    browseLoading.value = false
  }
}

const confirmBrowse = () => {
  if (!browseData.currentPath) return
  if (browseTarget.value === 'backup') {
    backupForm.path = browseData.currentPath
  } else {
    planForm.backupPath = browseData.currentPath
  }
  browseVisible.value = false
}

/* ============ 恢复 ============ */
const restoreVisible = ref(false)
const restoreLoading = ref(false)
const restoreSaving = ref(false)
const restoreList = ref<BackupRecordVO[]>([])
const restoreId = ref('')
/** 恢复方式：backup 从备份列表恢复 / upload 上传外部备份文件 */
const restoreTab = ref<'list' | 'upload'>('list')
const restoreFile = ref<File | null>(null)

/** 是否已选择恢复源 */
const canRestore = computed(() =>
  restoreTab.value === 'list' ? !!restoreId.value : !!restoreFile.value
)

const openRestoreDialog = async () => {
  restoreVisible.value = true
  restoreTab.value = 'list'
  restoreId.value = ''
  restoreFile.value = null
  restoreLoading.value = true
  try {
    const res = await getBackupPage({ pageNum: 1, pageSize: 200 })
    restoreList.value = res.data.records
  } finally {
    restoreLoading.value = false
  }
}

/** 选择外部备份文件（不自动上传，点击确认恢复时再提交） */
const handleFileChange = (uploadFile: UploadFile) => {
  restoreFile.value = uploadFile.raw ?? null
}

const handleRestore = async () => {
  if (!canRestore.value) {
    ElMessage.warning(restoreTab.value === 'list' ? '请选择备份记录' : '请选择备份文件')
    return
  }
  try {
    await ElMessageBox.confirm(
      '恢复操作会覆盖当前数据库数据，且恢复过程不可中断，确定继续吗？',
      '警告',
      { type: 'warning', confirmButtonText: '确认恢复', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  restoreSaving.value = true
  try {
    if (restoreTab.value === 'list') {
      await restoreBackup(restoreId.value)
    } else if (restoreFile.value) {
      await restoreUploadBackup(restoreFile.value)
    }
    ElMessage.success('恢复成功')
    restoreVisible.value = false
    await loadData()
  } finally {
    restoreSaving.value = false
  }
}

onMounted(() => {
  loadData()
  loadDefaultPath()
})
</script>

<style scoped>
.backup-card {
  border-radius: 6px;
}
.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;
}
.toolbar-left {
  display: flex;
  align-items: center;
  gap: 10px;
}
.filter-label {
  color: #606266;
  font-size: 14px;
  white-space: nowrap;
}
.date-range {
  width: 320px;
}
.toolbar-right {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.backup-table :deep(.el-table__header th) {
  background-color: #f5f7fa;
  color: #303133;
  font-weight: 600;
}
.file-name {
  font-family: Consolas, Menlo, Monaco, monospace;
  color: #303133;
}
.pagination {
  margin-top: 16px;
  justify-content: flex-end;
}
.path-row {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
}
.browse-btn {
  flex: 0 0 auto;
  color: #409eff;
  background-color: #ecf5ff;
  border-color: #b3d8ff;
}
.full-width {
  width: 100%;
}
.frequency-row {
  display: flex;
  align-items: center;
  gap: 10px;
}
.frequency-text {
  color: #303133;
  font-size: 14px;
  white-space: nowrap;
}
.stop-checkbox {
  margin-top: 4px;
}
.browse-current {
  display: flex;
  align-items: center;
  padding: 8px 12px;
  margin-bottom: 8px;
  border-radius: 4px;
  background-color: #f5f7fa;
  font-size: 13px;
}
.browse-current-label {
  color: #909399;
  white-space: nowrap;
}
.browse-current-path {
  color: #303133;
  word-break: break-all;
}
.browse-body {
  display: flex;
  gap: 12px;
  min-height: 220px;
}
.browse-drives {
  flex: 0 0 120px;
  width: 120px;
  max-height: 320px;
  overflow-y: auto;
  padding: 6px;
  border: 1px solid #ebeef5;
  border-radius: 4px;
  background-color: #fafbfc;
}
.browse-drives-title {
  padding: 4px 8px 8px;
  color: #909399;
  font-size: 12px;
}
.browse-drive-item {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 34px;
  padding: 0 8px;
  border-radius: 4px;
  color: #303133;
  font-size: 13px;
  cursor: pointer;
  transition: background-color 0.2s ease, color 0.2s ease;
}
.browse-drive-item:hover {
  background-color: #ecf5ff;
  color: #409eff;
}
.browse-drive-item.is-active {
  background-color: #ecf5ff;
  color: #409eff;
  font-weight: 600;
}
.browse-main {
  flex: 1;
  min-width: 0;
}
.browse-toolbar {
  height: 24px;
}
.browse-list {
  min-height: 180px;
  max-height: 320px;
  overflow-y: auto;
  border: 1px solid #ebeef5;
  border-radius: 4px;
}
.browse-item {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 38px;
  padding: 0 12px;
  cursor: pointer;
  border-bottom: 1px solid #f5f7fa;
  transition: background-color 0.2s ease;
}
.browse-item:last-child {
  border-bottom: none;
}
.browse-item:hover {
  background-color: #ecf5ff;
}
.browse-icon {
  color: #e6a23c;
  font-size: 16px;
}
.browse-name {
  color: #303133;
  font-size: 14px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.restore-alert {
  margin-bottom: 8px;
}
.restore-tabs :deep(.el-tabs__header) {
  margin-bottom: 14px;
}
.restore-label {
  margin-bottom: 10px;
  color: #606266;
  font-size: 14px;
}
.restore-select {
  width: 100%;
}
.restore-upload {
  display: block;
}
.restore-upload :deep(.el-upload-dragger) {
  padding: 28px 10px;
  border: 1px dashed #a8c7fa;
  border-radius: 6px;
  background-color: #fafcff;
}
.upload-icon {
  font-size: 48px;
  color: #a8abb2;
}
.upload-text {
  margin-top: 8px;
  color: #606266;
  font-size: 14px;
}
.upload-text em {
  color: #409eff;
  font-style: normal;
}
.upload-hint {
  margin-top: 8px;
  color: #909399;
  font-size: 12px;
}
.upload-selected {
  margin-top: 8px;
  color: #303133;
  font-size: 13px;
}
.restore-steps {
  margin-top: 20px;
  padding: 14px 16px;
  border: 1px solid #fde2e2;
  border-radius: 6px;
  background-color: #fef0f0;
  color: #606266;
  font-size: 13px;
}
.restore-steps-title {
  margin-bottom: 6px;
}
.restore-steps ol {
  margin: 0;
  padding-left: 20px;
  line-height: 24px;
}
</style>

<style>
/* 弹窗被 teleport 到 body，使用全局样式定制表单标签与间距 */
.backup-dialog .el-dialog__header {
  padding-bottom: 16px;
}
.backup-dialog .el-dialog__title {
  font-size: 20px;
  font-weight: 500;
  color: #303133;
}
.backup-dialog .el-form-item__label {
  color: #303133;
  font-size: 15px;
  font-weight: 400;
}
.backup-dialog .el-form-item {
  margin-bottom: 22px;
}
</style>
