<template>
  <div class="approval-page">
    <!-- 筛选区 -->
    <el-card shadow="never" class="query-card">
      <el-form :inline="true" :model="queryForm" class="query-form">
        <el-form-item label="项目名称">
          <el-input
            v-model="queryForm.projectName"
            placeholder="请输入项目名称"
            clearable
            @keyup.enter="handleQuery"
          />
        </el-form-item>
        <el-form-item label="项目类别">
          <el-select v-model="queryForm.projectCategory" placeholder="全部" clearable>
            <el-option
              v-for="item in dictOptions('xiang_mu_lei_bie')"
              :key="item.dictValue"
              :label="item.dictLabel"
              :value="item.dictValue"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="项目类型">
          <el-select v-model="queryForm.projectType" placeholder="全部" clearable>
            <el-option
              v-for="item in dictOptions('xiang_mu_lei_xing')"
              :key="item.dictValue"
              :label="item.dictLabel"
              :value="item.dictValue"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="提交时间" class="query-item--date">
          <el-date-picker
            v-model="dateRange"
            type="daterange"
            value-format="YYYY-MM-DD"
            range-separator="至"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
          />
        </el-form-item>
        <el-form-item class="query-item--actions">
          <el-button type="primary" icon="Search" @click="handleQuery">查询</el-button>
          <el-button icon="Refresh" @click="handleReset">刷新</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 页签 + 树形表格 -->
    <el-card shadow="never" class="list-card">
      <el-tabs v-model="activeTab" @tab-change="handleTabChange">
        <el-tab-pane name="pending">
          <template #label>待审核<span class="tab-count">({{ counts.pending }})</span></template>
        </el-tab-pane>
        <el-tab-pane name="rejected">
          <template #label>已驳回<span class="tab-count">({{ counts.rejected }})</span></template>
        </el-tab-pane>
      </el-tabs>

      <el-table
        v-loading="loading"
        :data="visibleRows"
        row-key="rowKey"
        border
        stripe
        class="approval-table"
        :row-class-name="rowClassName"
        @row-click="handleRowClick"
      >
        <el-table-column label="项目编号" width="210">
          <template #default="{ row }">
            <span class="approval-code-line">
              <span
                v-if="row.hasChildren"
                class="tree-toggle"
                :class="{ 'tree-toggle--declare': row.nodeType === 'declare' }"
                :title="collapsedKeys.has(row.rowKey) ? '展开' : '收起'"
                @click.stop="toggleRow(row.rowKey)"
              >
                <el-icon :class="{ 'is-expanded': !collapsedKeys.has(row.rowKey) }">
                  <ArrowRight />
                </el-icon>
              </span>
              <span
                v-else
                class="tree-toggle"
                :class="{ 'tree-toggle--detail': row.nodeType === 'detail' }"
              />
              <!-- 二级申报节点：蓝色文件夹小标签 -->
              <el-icon
                v-if="row.nodeType === 'declare'"
                class="detail-type-icon detail-type-icon--folder"
              >
                <svg xmlns="http://www.w3.org/2000/svg" width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="#22619e" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
                  <path d="m6 14 1.45-2.9A2 2 0 0 1 9.24 10H20a2 2 0 0 1 1.94 2.5l-1.55 6a2 2 0 0 1-1.94 1.5H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h3.9a2 2 0 0 1 1.69.9l.81 1.2a2 2 0 0 0 1.67.9H18a2 2 0 0 1 2 2v2"/>
                </svg>
              </el-icon>
              <!-- 三级明细按类型区分图标：农户为头像图标，公共基础设施为设施图标 -->
              <el-icon
                v-if="row.nodeType === 'detail'"
                class="detail-type-icon"
                :class="row.detailType === 'FACILITY' ? 'detail-type-icon--facility' : 'detail-type-icon--household'"
              >
                <OfficeBuilding v-if="row.detailType === 'FACILITY'" />
                <UserFilled v-else />
              </el-icon>
              <el-tooltip
                :content="row.code"
                placement="top"
                :show-after="200"
              >
                <span class="tree-code" :class="{ 'tree-code--detail': row.nodeType === 'detail' }">
                  {{ row.code }}
                </span>
              </el-tooltip>
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="name" label="项目名称" min-width="240" show-overflow-tooltip />
        <el-table-column prop="category" label="项目类别" width="140" show-overflow-tooltip />
        <el-table-column prop="source" label="项目类型" width="120" show-overflow-tooltip />
        <el-table-column label="项目预算（元）" width="150" align="right">
          <template #default="{ row }">{{ formatAmount(row.budget) }}</template>
        </el-table-column>
        <el-table-column prop="leader" label="负责人" width="100" show-overflow-tooltip />
        <el-table-column label="立项日期" width="140">
          <template #default="{ row }">{{ $formatDate(row.submitTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="240" fixed="right">
          <template #default="{ row }">
            <div class="action-buttons">
              <el-button v-if="canView" link type="primary" @click.stop="openView(row)">查看</el-button>
              <template v-if="activeTab === 'pending' && row.nodeType === 'approval'">
                <el-button v-if="canEdit" link type="primary" @click.stop="openEdit(row)">编辑</el-button>
                <el-button v-if="canApprove" link type="success" @click.stop="handleApprove(row)">通过</el-button>
                <el-button v-if="canReject" link type="danger" @click.stop="handleReject(row)">驳回</el-button>
              </template>
              <template v-if="activeTab === 'rejected' && row.nodeType === 'approval'">
                <el-button v-if="canReturn" link type="warning" @click.stop="handleReturn(row)">退回</el-button>
              </template>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        v-model:current-page="pageNum"
        v-model:page-size="pageSize"
        :page-sizes="[10, 20, 50]"
        :total="total"
        layout="total, sizes, prev, pager, next, jumper"
        class="pagination"
        @size-change="handleQuery"
        @current-change="loadData"
      />
    </el-card>

    <!-- 查看弹窗：项目信息 + 项目明细 / 申报信息 / 明细信息 -->
    <el-dialog v-model="viewVisible" :title="viewTitle" width="1000px" destroy-on-close class="approval-view-dialog">
      <!-- 一级：项目立项 / 项目申报 双页签 -->
      <template v-if="viewMode === 'approval' && viewApproval">
        <el-tabs v-model="viewTab">
          <el-tab-pane label="项目立项" name="info">
            <el-descriptions :column="2" border>
              <el-descriptions-item label="项目编号">{{ viewApproval.approvalCode }}</el-descriptions-item>
              <el-descriptions-item label="项目名称">{{ viewApproval.projectName }}</el-descriptions-item>
              <el-descriptions-item label="项目类别">
                {{ dictLabel('xiang_mu_lei_bie', viewApproval.projectCategory) }}
              </el-descriptions-item>
              <el-descriptions-item label="项目类型">
                {{ dictLabel('xiang_mu_lei_xing', viewApproval.projectType) }}
              </el-descriptions-item>
              <el-descriptions-item label="项目预算">{{ formatAmount(viewApproval.budget) }} 元</el-descriptions-item>
              <el-descriptions-item label="负责人">{{ viewApproval.leader || '-' }}</el-descriptions-item>
              <el-descriptions-item label="提交时间">{{ $formatDate(viewApproval.submitTime) }}</el-descriptions-item>
              <el-descriptions-item label="备注" :span="2">{{ viewApproval.remark || '-' }}</el-descriptions-item>
            </el-descriptions>

            <el-divider content-position="left">立项资料附件</el-divider>
            <el-empty v-if="!viewApprovalAttachments.length" description="暂无附件" :image-size="60" />
            <el-table v-else :data="viewApprovalAttachments" size="small" border>
              <el-table-column label="附件类型" width="120" align="center">
                <template #default="{ row }">
                  {{ dictLabel('li_xiang_fu_jian_lei_xing', row.attachmentType) || '-' }}
                </template>
              </el-table-column>
              <el-table-column label="文件名称" min-width="220">
                <template #default="{ row }">
                  <div class="attachment-file-cell">
                    <span
                      class="attachment-file-name"
                      :title="row.fileName"
                      @click="openViewAttachment(row)"
                    >{{ row.fileName }}</span>
                    <el-icon
                      class="attachment-file-download"
                      title="下载"
                      @click.stop="openViewAttachment(row, true)"
                    >
                      <Download />
                    </el-icon>
                  </div>
                </template>
              </el-table-column>
              <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
            </el-table>
          </el-tab-pane>

          <el-tab-pane label="项目申报" name="declare" class="declare-pane">
            <el-empty v-if="!viewDeclareTree.length" description="暂无申报明细" :image-size="80" />
            <el-table
              v-else
              :data="pagedDeclareTree"
              row-key="rowKey"
              :tree-props="{ children: 'children' }"
              default-expand-all
              border
              class="declare-tree-table"
              :row-class-name="rowClassName"
            >
              <el-table-column label="申报编号" width="190">
                <template #default="{ row }">
                  <!-- declare 节点显示文件夹标签，detail 节点显示农户/设施类型图标，图标与编号强制同行 -->
                  <span class="detail-code-line" :class="{ 'detail-code-line--detail': row.nodeType === 'detail' }">
                    <el-icon
                      v-if="row.nodeType === 'declare'"
                      class="detail-type-icon detail-type-icon--folder"
                    >
                                      <svg xmlns="http://www.w3.org/2000/svg" width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="#22619e" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m6 14 1.45-2.9A2 2 0 0 1 9.24 10H20a2 2 0 0 1 1.94 2.5l-1.55 6a2 2 0 0 1-1.94 1.5H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h3.9a2 2 0 0 1 1.69.9l.81 1.2a2 2 0 0 0 1.67.9H18a2 2 0 0 1 2 2v2"/></svg>
                    </el-icon>
                    <el-icon
                      v-else
                      class="detail-type-icon"
                      :class="row.detailType === 'FACILITY' ? 'detail-type-icon--facility' : 'detail-type-icon--household'"
                    >
                      <OfficeBuilding v-if="row.detailType === 'FACILITY'" />
                      <UserFilled v-else />
                    </el-icon>
                    <el-tooltip
                      :content="row.code || '-'"
                      placement="top"
                      :show-after="200"
                    >
                      <span class="tree-code" :class="{ 'tree-code--detail': row.nodeType === 'detail' }">
                        {{ row.code || '-' }}
                      </span>
                    </el-tooltip>
                  </span>
                </template>
              </el-table-column>
              <el-table-column label="申报标题" min-width="190" show-overflow-tooltip>
                <template #default="{ row }">{{ row.title || '-' }}</template>
              </el-table-column>
              <el-table-column label="申报类型" width="110">
                <template #default="{ row }">
                  <template v-if="row.nodeType === 'declare'">
                    {{ dictLabel('shen_bao_lei_xing', row.declareType) || '-' }}
                  </template>
                  <template v-else>{{ detailTypeLabel(row.detailType) }}</template>
                </template>
              </el-table-column>
              <el-table-column label="申报类别" width="140">
                <template #default="{ row }">
                  <!-- 一级申报显示申报类别；农户/设施明细的事项说明同列展示 -->
                  <template v-if="row.nodeType === 'declare'">
                    {{ dictLabel('shen_bao_lei_bie', row.declareCategory) || '-' }}
                  </template>
                  <template v-else>{{ row.remark || '-' }}</template>
                </template>
              </el-table-column>
              <el-table-column label="申报金额（元）" width="130" align="right">
                <template #default="{ row }">{{ formatAmount(row.amount) }}</template>
              </el-table-column>
              <el-table-column label="所属村组" width="100">
                <template #default="{ row }">{{ row.villageName || '-' }}</template>
              </el-table-column>
              <el-table-column label="申报材料附件" width="110" align="center">
                <template #default="{ row }">
                  <template v-if="row.nodeType === 'declare'">
                    <el-button
                      v-if="row.attachments?.length"
                      type="primary"
                      link
                      :underline="false"
                      class="declare-attach-btn"
                      @click.stop="openDeclareAttachDialog(row)"
                    >
                      附件 ({{ row.attachments.length }})
                    </el-button>
                    <span v-else class="declare-no-attachment-text">暂无附件</span>
                  </template>
                  <span v-else>-</span>
                </template>
              </el-table-column>
            </el-table>
            <!-- 项目申报分页：仅对一级申报节点分页，明细随父节点展开 -->
            <el-pagination
              v-if="viewDeclareTree.length"
              v-model:current-page="declarePageNum"
              v-model:page-size="declarePageSize"
              :page-sizes="[10, 20, 50]"
              :total="viewDeclareTree.length"
              layout="total, sizes, prev, pager, next"
              class="declare-pagination"
              @size-change="handleDeclareSizeChange"
            />
          </el-tab-pane>
        </el-tabs>
      </template>

      <!-- 二级：事项申报 / 申报明细 双页签 -->
      <template v-else-if="viewMode === 'declare' && viewDeclare">
        <el-tabs v-model="declareViewTab">
          <el-tab-pane label="事项申报" name="info">
            <el-descriptions :column="2" border>
              <el-descriptions-item label="申报编号">{{ viewDeclare.declareCode || '-' }}</el-descriptions-item>
              <el-descriptions-item label="申报标题">{{ viewDeclare.declareName }}</el-descriptions-item>
              <el-descriptions-item label="申报类别">
                {{ dictLabel('shen_bao_lei_bie', viewDeclare.declareCategory) || '-' }}
              </el-descriptions-item>
              <el-descriptions-item label="申报类型">
                {{ dictLabel('shen_bao_lei_xing', viewDeclare.declareType) || '-' }}
              </el-descriptions-item>
              <el-descriptions-item label="申报金额">{{ formatAmount(viewDeclare.budget) }} 元</el-descriptions-item>
              <el-descriptions-item label="申报内容" :span="2">{{ viewDeclare.declareContent || '-' }}</el-descriptions-item>
            </el-descriptions>
            <el-divider content-position="left">申报材料附件</el-divider>
            <el-empty v-if="!viewDeclare.attachments?.length" description="暂无申报材料附件" :image-size="60" />
            <el-table v-else :data="viewDeclare.attachments" size="small" border>
              <el-table-column label="附件类型" width="120" align="center">
                <template #default="{ row }">
                  {{ dictLabel('li_xiang_fu_jian_lei_xing', row.attachmentType) || '-' }}
                </template>
              </el-table-column>
              <el-table-column label="文件名称" min-width="220">
                <template #default="{ row }">
                  <div class="attachment-file-cell">
                    <span
                      class="attachment-file-name"
                      :title="row.fileName"
                      @click="openViewAttachment(row)"
                    >{{ row.fileName }}</span>
                    <el-icon
                      class="attachment-file-download"
                      title="下载"
                      @click.stop="openViewAttachment(row, true)"
                    >
                      <Download />
                    </el-icon>
                  </div>
                </template>
              </el-table-column>
              <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
            </el-table>
          </el-tab-pane>

          <el-tab-pane label="申报明细" name="detail">
            <el-table :data="pagedDeclareDetails" size="small" border>
              <el-table-column label="明细类型" width="110">
                <template #default="{ row }">{{ detailTypeLabel(row.detailType) }}</template>
              </el-table-column>
              <el-table-column prop="targetName" label="农户/设施名称" min-width="140" />
              <el-table-column prop="targetCode" label="户号/编码" width="140" />
              <el-table-column prop="regionName" label="所属区划" width="120" />
              <el-table-column label="金额（元）" width="130" align="right">
                <template #default="{ row }">{{ formatAmount(row.amount) }}</template>
              </el-table-column>
              <el-table-column prop="remark" label="事项说明" min-width="140" show-overflow-tooltip />
              <el-table-column label="附件" width="110" align="center">
                <template #default="{ row }">
                  <el-button
                    v-if="row.attachments?.length"
                    type="primary"
                    link
                    :underline="false"
                    class="declare-attach-btn"
                    @click.stop="openDetailAttachDialog(row)"
                  >
                    附件 ({{ row.attachments.length }})
                  </el-button>
                  <span v-else>-</span>
                </template>
              </el-table-column>
            </el-table>
            <!-- 申报明细分页 -->
            <el-pagination
              v-if="detailTotal"
              v-model:current-page="detailPageNum"
              v-model:page-size="detailPageSize"
              :page-sizes="[10, 20, 50]"
              :total="detailTotal"
              layout="total, sizes, prev, pager, next"
              class="declare-pagination"
              @size-change="handleDetailSizeChange"
            />
          </el-tab-pane>
        </el-tabs>
      </template>

      <!-- 三级：明细信息 -->
      <template v-else-if="viewMode === 'detail' && viewDetail">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="明细类型">{{ detailTypeLabel(viewDetail.detailType) }}</el-descriptions-item>
          <el-descriptions-item label="农户/设施名称">{{ viewDetail.targetName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="户号/编码">{{ viewDetail.targetCode || '-' }}</el-descriptions-item>
          <el-descriptions-item label="所属区划">{{ viewDetail.regionName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="申报金额">{{ formatAmount(viewDetail.amount) }} 元</el-descriptions-item>
          <el-descriptions-item label="事项说明">{{ viewDetail.remark || '-' }}</el-descriptions-item>
        </el-descriptions>
        <el-divider content-position="left">申报材料附件</el-divider>
        <el-empty v-if="!viewDetailAttachments.length" description="暂无申报材料附件" :image-size="60" />
        <el-table v-else :data="viewDetailAttachments" size="small" border>
          <el-table-column label="附件类型" width="120" align="center">
            <template #default="{ row }">
              {{ dictLabel('fu_jian_lei_xing', row.attachmentType) || '-' }}
            </template>
          </el-table-column>
          <el-table-column label="文件名称" min-width="220">
            <template #default="{ row }">
              <div class="attachment-file-cell">
                <span
                  class="attachment-file-name"
                  :title="row.fileName"
                  @click="openViewAttachment(row)"
                >{{ row.fileName }}</span>
                <el-icon
                  class="attachment-file-download"
                  title="下载"
                  @click.stop="openViewAttachment(row, true)"
                >
                  <Download />
                </el-icon>
              </div>
            </template>
          </el-table-column>
          <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
        </el-table>
      </template>

      <template #footer>
        <el-button @click="viewVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 申报材料附件明细弹窗 -->
    <el-dialog
      v-model="declareAttachDialogVisible"
      :title="declareAttachDialogTitle"
      width="720px"
      destroy-on-close
      append-to-body
    >
      <el-empty v-if="!declareAttachDialogList.length" description="暂无附件" :image-size="60" />
      <el-table v-else :data="declareAttachDialogList" size="small" border>
        <el-table-column label="附件类型" width="120" align="center">
          <template #default="{ row }">
            {{ dictLabel(declareAttachDictType, row.attachmentType) || '-' }}
          </template>
        </el-table-column>
        <el-table-column label="文件名" min-width="260">
          <template #default="{ row }">
            <div class="attachment-file-cell">
              <span
                class="attachment-file-name"
                :title="row.fileName"
                @click="openViewAttachment(row)"
              >{{ row.fileName }}</span>
              <el-icon
                class="attachment-file-download"
                title="下载"
                @click.stop="openViewAttachment(row, true)"
              >
                <Download />
              </el-icon>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="140" show-overflow-tooltip />
      </el-table>
      <template #footer>
        <el-button @click="declareAttachDialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- ========== 立项编辑弹窗（与申报审核已通过页签新建立项弹窗完全一致） ========== -->
    <el-dialog
      v-model="approvalDialog.visible"
      title="编辑立项申请"
      width="780px"
      :close-on-click-modal="false"
      destroy-on-close
      append-to-body
    >
      <el-form :model="approvalDialog.form" :rules="approvalRules" ref="approvalFormRef" label-width="110px">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="项目编号" prop="approvalCode">
              <el-input v-model="approvalDialog.form.approvalCode" placeholder="请填写项目编号" maxlength="32" disabled />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="项目名称" prop="projectName">
              <el-input v-model="approvalDialog.form.projectName" placeholder="请填写立项项目名称" maxlength="255" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="项目类型" prop="projectType">
              <el-select v-model="approvalDialog.form.projectType" placeholder="请选择" style="width:100%">
                <el-option v-for="d in approvalProjectTypeOpts" :key="d.dictValue" :label="d.dictLabel" :value="d.dictValue" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="项目类别" prop="projectCategory">
              <el-select v-model="approvalDialog.form.projectCategory" placeholder="请选择" style="width:100%">
                <el-option v-for="d in approvalProjectCategoryOpts" :key="d.dictValue" :label="d.dictLabel" :value="d.dictValue" />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="项目预算（元）">
              <el-input-number v-model="approvalDialog.form.budget" :min="0" :precision="2" style="width:100%" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="负责人">
              <el-input v-model="approvalDialog.form.leader" placeholder="选填" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="申报人">
              <el-input v-model="approvalDialog.form.applyBy" placeholder="选填" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="立项日期">
              <el-date-picker
                v-model="approvalDialog.form.establishDate"
                type="date"
                placeholder="选填，默认当天"
                value-format="YYYY-MM-DD"
                style="width:100%"
              />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="所属乡镇">
              <el-input :model-value="approvalDialog.form.townName" disabled placeholder="自动带出（从申报单提取）" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="建设依据" prop="remark">
          <el-input v-model="approvalDialog.form.remark" type="textarea" :rows="3" maxlength="1000" show-word-limit placeholder="请填写立项依据 / 必要性 / 预期效果" />
        </el-form-item>

        <!-- 关联申报单（卡片式，和立项资料附件风格统一） -->
        <el-form-item label="关联申报单">
          <div class="approval-section">
            <div class="section-head">
              <span class="section-title">— 关联申报单 —</span>
              <el-button link type="primary" size="small" @click="openApprovalDeclPicker">
                + 新增申报单
              </el-button>
            </div>
            <div v-if="approvalDialog.declarationRows.length === 0" class="section-empty">
              暂无关联申报单，点击右上角"+ 新增申报单"从已通过的申报单中选择
            </div>
            <div v-for="(item, idx) in approvalDialog.declarationRows" :key="idx" class="decl-card">
              <el-input :model-value="`#${idx + 1}`" disabled class="decl-no" />
              <el-input v-model="item.businessCode" disabled placeholder="申报编号" class="decl-code" />
              <el-input v-model="item.title" disabled placeholder="申报标题" class="decl-title" />
              <el-input
                :model-value="item.amount != null ? `¥ ${formatAmount(item.amount)}` : '—'"
                disabled
                class="decl-amount"
              />
              <el-tag v-if="item.detailIds?.length" size="small" type="info">已选明细 {{ item.detailIds.length }} 条</el-tag>
              <el-button link type="primary" size="small" @click="openDetailPicker(idx)">选明细</el-button>
              <el-button link type="danger" size="small" :icon="Delete" @click="removeApprovalDecl(idx)" />
            </div>
          </div>
        </el-form-item>

        <!-- 立项资料附件：卡片式 + 三列表头 -->
        <el-form-item label="立项资料附件">
          <div class="approval-section">
            <div class="section-head">
              <span class="section-title">— 立项资料附件 —</span>
              <el-button
                link type="primary" size="small" icon="Plus"
                @click="addApprovalAttachment"
              >+ 添加附件</el-button>
            </div>
            <div v-if="approvalDialog.form.attachments.length === 0" class="section-empty">暂无附件，点击右上角"+ 添加附件"即可</div>
            <div v-for="(row, idx) in approvalDialog.form.attachments" :key="idx" class="att-card">
              <div class="att-card-head">
                <span class="att-card-index">{{ idx + 1 }}</span>
                <span class="att-card-title">附件 #{{ idx + 1 }}</span>
                <el-button link type="danger" size="small" :icon="Delete" @click="approvalDialog.form.attachments.splice(idx, 1)">删除</el-button>
              </div>
              <div class="att-card-body">
                <el-form-item label="附件类型" label-width="72px" class="att-field att-field-type">
                  <el-select v-model="row.attachmentType" placeholder="请选择类型" style="width:100%">
                    <el-option v-for="d in approvalAttachmentTypeOpts" :key="d.dictValue" :label="d.dictLabel" :value="d.dictValue" />
                  </el-select>
                </el-form-item>
                <el-form-item label="上传附件" label-width="72px" class="att-field att-field-upload">
                  <el-upload
                    :action="fileUploadAction"
                    :headers="fileUploadHeaders"
                    :data="{ bizModule: 'approval', bucket: 'archive-formal' }"
                    :show-file-list="false"
                    multiple
                    :before-upload="(file: File) => beforeApprovalAttUpload(file, row)"
                    :on-success="(res: any) => onApprovalAttUploadSuccess(res, row)"
                    :on-error="(err: any) => onApprovalAttUploadError(err, row)"
                  >
                    <el-button>
                      <el-icon><UploadFilled /></el-icon>
                      {{ row.files.length ? '继续添加文件' : '点击选择文件' }}
                    </el-button>
                  </el-upload>
                  <span v-if="row.uploading" class="att-uploading">正在上传 {{ row.uploading }} 个文件...</span>
                  <div v-if="row.files.length" class="att-file-list">
                    <div v-for="(file, fileIdx) in row.files" :key="`${file.fileKey || file.fileName}_${fileIdx}`" class="att-file-item">
                      <span class="att-fname" :title="file.fileName">✓ {{ file.fileName }}</span>
                      <el-icon class="att-file-remove" title="移除文件" @click="removeApprovalAttachmentFile(row, fileIdx)"><Close /></el-icon>
                    </div>
                  </div>
                </el-form-item>
                <el-form-item label="备注" label-width="72px" class="att-field att-field-remark">
                  <el-input v-model="row.remark" placeholder="选填" maxlength="200" />
                </el-form-item>
              </div>
            </div>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="approvalDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="approvalDialog.submitting" @click="handleSubmitEdit">保存</el-button>
      </template>
    </el-dialog>

    <!-- ========== 选已通过申报单弹窗（给"新增申报单"按钮用） ========== -->
    <el-dialog
      v-model="pickDialog.visible"
      title="选择已通过的申报单"
      width="860px"
      :close-on-click-modal="false"
      destroy-on-close
      append-to-body
    >
      <div class="pick-query-bar">
        <el-input
          v-model="pickDialog.query.title"
          placeholder="按申报标题搜索"
          clearable
          style="width:240px"
          @keyup.enter="loadPickDeclarations"
        />
        <el-select
          v-model="pickDialog.query.townCode"
          placeholder="按所属乡镇筛选"
          clearable
          style="width:200px"
        >
          <el-option v-for="t in townOptions" :key="t.code" :label="t.name" :value="t.code" />
        </el-select>
        <el-button type="primary" :loading="pickDialog.loading" @click="loadPickDeclarations">查询</el-button>
        <el-button @click="resetPickQuery">重置</el-button>
      </div>

      <el-table
        ref="pickTableRef"
        :data="pickTreeData"
        :loading="pickDialog.loading"
        row-key="_pickKey"
        :tree-props="{ children: '_children', hasChildren: '_children.length > 0' }"
        height="420"
        :row-class-name="pickRowClassName"
        @selection-change="onPickSelectionChange"
      >
        <el-table-column type="selection" width="45" :selectable="isPickRowSelectable" />
        <el-table-column label="申报编号 / 户主" min-width="200">
          <template #default="{ row }">
            <template v-if="row._pickKind === 'decl'">
              {{ row.businessCode }}
              <el-tag v-if="row._forced" size="small" type="primary" effect="plain" style="margin-left:6px">已关联</el-tag>
            </template>
            <template v-else>
              <el-tag
                size="small"
                :type="row._pickKind === 'household' ? 'primary' : 'success'"
                style="margin-right:6px"
              >{{ row._pickKind === 'household' ? '农户' : '公建' }}</el-tag>
              {{ row._pickName }}
            </template>
          </template>
        </el-table-column>
        <el-table-column label="申报标题" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ row._pickKind === 'decl' ? row.title : '' }}</template>
        </el-table-column>
        <el-table-column label="所属村组" min-width="140">
          <template #default="{ row }">{{ row.snapshotRegionName || row.townName || '—' }}</template>
        </el-table-column>
        <el-table-column label="金额(元)" width="120" align="right">
          <template #default="{ row }">
            {{ row.amount != null ? `¥ ${formatAmount(row.amount)}` : '—' }}
          </template>
        </el-table-column>
      </el-table>

      <div class="pick-pagination">
        <span class="pick-selected-hint" v-if="pickDialog.selected.length">
          已选 {{ pickDialog.selected.length }} 条（灰色为已在关联列表中的）
        </span>
        <el-pagination
          background
          :current-page="pickDialog.query.pageNum"
          :page-size="pickDialog.query.pageSize"
          :page-sizes="[10, 20, 50]"
          :total="pickDialog.total"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="(s: number) => { pickDialog.query.pageSize = s; loadPickDeclarations() }"
          @current-change="(p: number) => { pickDialog.query.pageNum = p; loadPickDeclarations() }"
        />
      </div>

      <template #footer>
        <el-button @click="pickDialog.visible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="pickDialog.loading"
          :disabled="pickDialog.selected.length === 0"
          @click="confirmAddPickedDecls"
        >确认添加（{{ pickDialog.selected.length }}）</el-button>
      </template>
    </el-dialog>

    <!-- ========== 选明细弹窗（在关联申报单卡片上点"选明细"按钮用） ========== -->
    <el-dialog
      v-model="detailPickDialog.visible"
      title="调整关联明细"
      width="780px"
      :close-on-click-modal="false"
      destroy-on-close
      append-to-body
    >
      <div v-if="detailPickDialog.loading" style="padding:20px;text-align:center;color:#909399">正在加载明细...</div>
      <template v-else>
        <div class="detail-pick-head">
          申报单：{{ detailPickDialog.rowRef?.businessCode || '' }}
          <span style="margin-left:8px;color:#909399">— {{ detailPickDialog.rowRef?.title || '' }}</span>
          <el-button link type="primary" size="small" style="margin-left:auto" @click="detailPickCheckAll">全选</el-button>
          <el-button link type="danger" size="small" @click="detailPickClearAll">清空</el-button>
        </div>
        <el-table
          ref="detailPickTableRef"
          :data="detailPickDialog.allDetails"
          height="360"
          row-key="_pickKey"
          @selection-change="(rows: any[]) => { detailPickDialog.pickedIds = rows.map((r: any) => String(r._pickKey)) }"
        >
          <el-table-column type="selection" width="45" />
          <el-table-column label="类型" width="90" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="row._pickKind === 'household' ? 'primary' : 'success'">
                {{ row._pickKind === 'household' ? '农户' : '公建' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="名称 / 户主" min-width="180">
            <template #default="{ row }">{{ row._pickName }}</template>
          </el-table-column>
          <el-table-column label="所属村组" prop="snapshotRegionName" min-width="140" show-overflow-tooltip />
          <el-table-column label="金额(元)" width="120" align="right">
            <template #default="{ row }">¥ {{ formatAmount(row.amount) }}</template>
          </el-table-column>
        </el-table>
        <div class="pick-selected-hint" style="margin-top:8px">
          当前已选 {{ detailPickDialog.pickedIds.length }} / {{ detailPickDialog.allDetails.length }} 条
          <span v-if="detailPickDialog.allDetails.length === 0" style="color:#f56c6c">该申报单下暂无已通过的明细</span>
        </div>
      </template>
      <template #footer>
        <el-button @click="detailPickDialog.visible = false">取消</el-button>
        <el-button type="primary" :disabled="detailPickDialog.loading" @click="confirmDetailPick">确认保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted, nextTick } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { FormInstance, FormRules, UploadFile } from 'element-plus'
import { UploadFilled, Delete, Close } from '@element-plus/icons-vue'
import { useUserStore } from '@/stores/user'
import { getDictByType } from '@/api/dict'
import type { DictVO } from '@/types/system'
import { getPresignUrl } from '@/api/file'
import { getRegionList } from '@/api/region'
import {
  getReceivedDeclarationPage,
  getDeclarationDetail
} from '@/api/declaration'
import type { DeclarationDetailFull } from '@/api/declaration'
import {
  getApprovalPage,
  getApprovalCounts,
  getApprovalAttachments,
  updateApproval,
  approveApproval,
  rejectApproval,
  returnApproval,
  type ApprovalVO,
  type ApprovalDeclareNode,
  type ApprovalDetailNode,
  type ApprovalAttachmentVO,
  type ApprovalEditDTO,
  type ApprovalDeclareSelection,
  type ApprovalAttachmentItem
} from '@/api/approval'

/**
 * 立项管理
 * 所属菜单：项目全周期管控 → 立项管理
 * 数据为三级树形：立项项目 → 申报内容 → 农户/公共基础设施明细
 */
const userStore = useUserStore()

const canView = computed(() => userStore.hasPerm('project:approval:view'))
const canEdit = computed(() => userStore.hasPerm('project:approval:edit'))
const canApprove = computed(() => userStore.hasPerm('project:approval:approve'))
const canReject = computed(() => userStore.hasPerm('project:approval:reject'))
const canReturn = computed(() => userStore.hasPerm('project:approval:return'))

/* ============ 字典 ============ */
const dictMap = ref<Record<string, DictVO[]>>({})
const DICT_TYPES = [
  'xiang_mu_lei_bie',
  'xiang_mu_lei_xing',
  'xiang_mu_lai_yuan',
  'li_xiang_fu_jian_lei_xing',
  'fu_jian_lei_xing',
  'shen_bao_lei_bie',
  'shen_bao_lei_xing'
]
const dictOptions = (type: string): DictVO[] => dictMap.value[type] || []
const dictLabel = (type: string, value?: string): string => {
  if (!value) return ''
  const hit = dictOptions(type).find((item) => item.dictValue === value)
  return hit?.dictLabel || value
}
const detailTypeLabel = (value?: string): string => {
  if (value === 'HOUSEHOLD') return '农户'
  if (value === 'FACILITY') return '公共基础设施'
  return value || '-'
}

const loadDicts = async () => {
  const results = await Promise.all(DICT_TYPES.map((type) => getDictByType(type)))
  const map: Record<string, DictVO[]> = {}
  DICT_TYPES.forEach((type, index) => {
    map[type] = results[index].data || []
  })
  dictMap.value = map
}

/* ============ 筛选与列表 ============ */
type TabKey = 'pending' | 'rejected'

interface DisplayRow {
  rowKey: string
  nodeType: 'approval' | 'declare' | 'detail'
  /** 三级明细类型：HOUSEHOLD 农户 / FACILITY 公共基础设施 */
  detailType?: string
  code: string
  name: string
  category: string
  source: string
  budget?: number
  leader: string
  submitTime: string
  raw: ApprovalVO | ApprovalDeclareNode | ApprovalDetailNode
  children?: DisplayRow[]
  /** 是否含子节点，用于渲染展开箭头（表格数据传入前会剥离 children，避免 el-table 走树形模式） */
  hasChildren?: boolean
}

const activeTab = ref<TabKey>('pending')
const queryForm = reactive({
  projectName: '',
  projectCategory: '',
  /** 项目类型（字典 xiang_mu_lei_xing，对应后端 project_type 列） */
  projectType: ''
})
const dateRange = ref<[string, string] | null>(null)
const loading = ref(false)
const tableData = ref<DisplayRow[]>([])
const pageNum = ref(1)
const pageSize = ref(10)
const total = ref(0)
/** 三个页签的项目数量（按当前筛选条件） */
const counts = reactive<Record<'pending' | 'rejected', number>>({ pending: 0, rejected: 0 })

/** 已收起的节点集合（默认全部收起） */
const collapsedKeys = ref<Set<string>>(new Set())

/** 收集所有含子节点的行标识，用于默认收起全部树节点 */
const collectExpandableKeys = (rows: DisplayRow[]): Set<string> => {
  const keys = new Set<string>()
  const walk = (list: DisplayRow[]) => {
    list.forEach((row) => {
      if (row.children?.length) {
        keys.add(row.rowKey)
        walk(row.children)
      }
    })
  }
  walk(rows)
  return keys
}

/** 手写展开/收起，替代 el-table 树形模式，保证三个层级的缩进完全一致 */
const toggleRow = (key: string) => {
  const next = new Set(collapsedKeys.value)
  if (next.has(key)) {
    next.delete(key)
  } else {
    next.add(key)
  }
  collapsedKeys.value = next
}

const visibleRows = computed(() => {
  const rows: DisplayRow[] = []
  const walk = (list: DisplayRow[]) => {
    list.forEach((row) => {
      // 剥离 children 再交给表格，避免 el-table 因检测到 children 自动进入树形模式
      rows.push({ ...row, children: undefined })
      if (row.children?.length && !collapsedKeys.value.has(row.rowKey)) {
        walk(row.children)
      }
    })
  }
  walk(tableData.value)
  return rows
})

/** 三级明细行加类名，便于单独调小字号 */
const rowClassName = ({ row }: { row: { nodeType: string; hasChildren?: boolean } }): string => {
  const classes: string[] = []
  if (row.nodeType === 'approval') classes.push('approval-row-l1')
  else if (row.nodeType === 'declare') classes.push('approval-row-l2')
  else if (row.nodeType === 'detail') classes.push('approval-detail-row')
  if (row.hasChildren) classes.push('approval-row-expandable')
  return classes.join(' ')
}

/** 整行点击展开/收起：仅有子节点的行响应，操作列按钮已用 @click.stop 阻止冒泡 */
const handleRowClick = (row: DisplayRow) => {
  if (row.hasChildren) {
    toggleRow(row.rowKey)
  }
}

const toDisplay = (approval: ApprovalVO): DisplayRow => ({
  rowKey: `a_${approval.id}`,
  nodeType: 'approval',
  code: approval.approvalCode,
  name: approval.projectName,
  category: dictLabel('xiang_mu_lei_bie', approval.projectCategory),
  source: dictLabel('xiang_mu_lei_xing', approval.projectType),
  budget: approval.budget,
  leader: approval.leader || '',
  submitTime: approval.submitTime || '',
  raw: approval,
  hasChildren: (approval.children || []).length > 0,
  children: (approval.children || []).map((declare) => ({
    rowKey: `d_${declare.id}`,
    nodeType: 'declare',
    code: declare.declareCode || '',
    name: declare.declareName,
    category: dictLabel('shen_bao_lei_bie', declare.declareCategory),
    source: dictLabel('shen_bao_lei_xing', declare.declareType),
    budget: declare.budget,
    leader: '',
    submitTime: '',
    raw: declare,
    hasChildren: (declare.children || []).length > 0,
    children: [...(declare.children || [])]
      // 三级明细按类型分组：农户在前、公共基础设施在后
      .sort((a, b) => (a.detailType === 'FACILITY' ? 1 : 0) - (b.detailType === 'FACILITY' ? 1 : 0))
      .map((detail) => ({
        rowKey: `t_${detail.id}`,
        nodeType: 'detail',
        detailType: detail.detailType,
        code: detail.targetCode || '',
        name: detail.targetName || '',
        category: detailTypeLabel(detail.detailType),
        source: detail.regionName || '',
        budget: detail.amount,
        leader: '',
        submitTime: '',
        raw: detail
      }))
  }))
})

const loadData = async () => {
  loading.value = true
  // 同时刷新页签计数（不依赖当前页签，共享相同筛选条件）
  loadCounts()
  try {
    const res = await getApprovalPage({
      pageNum: pageNum.value,
      pageSize: pageSize.value,
      tab: activeTab.value,
      projectName: queryForm.projectName || undefined,
      projectCategory: queryForm.projectCategory || undefined,
      projectType: queryForm.projectType || undefined,
      startTime: dateRange.value?.[0],
      endTime: dateRange.value?.[1]
    })
    const records = res.data.records || []
    tableData.value = records.map(toDisplay)
    // 默认全部收起：仅展示一级立项行，展开后再逐级查看申报与明细
    collapsedKeys.value = collectExpandableKeys(tableData.value)
    total.value = res.data.total
  } finally {
    loading.value = false
  }
}

/** 按当前筛选条件刷新三个页签的数量（静默失败，不阻塞主流程） */
const loadCounts = async () => {
  try {
    const res = await getApprovalCounts({
      projectName: queryForm.projectName || undefined,
      projectCategory: queryForm.projectCategory || undefined,
      projectType: queryForm.projectType || undefined,
      startTime: dateRange.value?.[0],
      endTime: dateRange.value?.[1]
    })
    if (res.data) {
      counts.pending = res.data.pending ?? 0
      counts.rejected = res.data.rejected ?? 0
    }
  } catch {
    // 计数失败不影响主表格展示
  }
}

const handleQuery = () => {
  pageNum.value = 1
  loadData()
}

const handleReset = () => {
  queryForm.projectName = ''
  queryForm.projectCategory = ''
  queryForm.projectType = ''
  dateRange.value = null
  pageNum.value = 1
  loadData()
}

const handleTabChange = () => {
  pageNum.value = 1
  loadData()
}

/* ============ 状态与格式化 ============ */
const formatAmount = (value?: number | string | null): string => {
  if (value === null || value === undefined || value === '' || Number.isNaN(Number(value))) return '0.00'
  return Number(value).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

/* ============ 查看弹窗 ============ */
type ViewMode = 'approval' | 'declare' | 'detail'
const viewVisible = ref(false)
const viewMode = ref<ViewMode>('approval')
/** 立项查看弹窗的页签：info 项目立项 / declare 项目申报 */
const viewTab = ref<'info' | 'declare'>('info')
/** 申报查看弹窗的页签：info 事项申报 / detail 申报明细 */
const declareViewTab = ref<'info' | 'detail'>('info')
const viewApproval = ref<ApprovalVO | null>(null)
const viewDeclare = ref<ApprovalDeclareNode | null>(null)
const viewDetail = ref<ApprovalDetailNode | null>(null)
/** 查看弹窗中展示的立项资料附件（编辑保存后需同步可见） */
const viewAttachments = ref<ApprovalAttachmentVO[]>([])

/** 立项资料附件：仅 declareId 为空的整单级附件，申报材料附件在各自申报块中展示 */
const viewApprovalAttachments = computed(() => viewAttachments.value.filter((item) => !item.declareId))

/** 三级明细查看的申报材料附件：展示明细自身（农户/公建明细行）的附件，而非所属申报单的附件 */
const viewDetailAttachments = computed<ApprovalAttachmentVO[]>(() => viewDetail.value?.attachments || [])

/** 项目明细树形行：一级申报，二级农户/设施明细 */
interface DeclareTreeRow {
  rowKey: string
  nodeType: 'declare' | 'detail'
  code: string
  title: string
  declareType?: string
  declareCategory?: string
  detailType?: string
  /** 申报金额：申报节点取预算，明细节点取金额 */
  amount?: number
  townName?: string
  villageName?: string
  remark?: string
  attachments?: ApprovalAttachmentVO[]
  children?: DeclareTreeRow[]
}

/** 查看弹窗的项目明细树：申报为一级节点，农户/设施明细为二级节点 */
const viewDeclareTree = computed<DeclareTreeRow[]>(() =>
  (viewApproval.value?.children || []).map((declare) => ({
    rowKey: `d_${declare.id}`,
    nodeType: 'declare' as const,
    code: declare.declareCode || '',
    title: declare.declareName,
    declareType: declare.declareType,
    declareCategory: declare.declareCategory,
    amount: declare.budget,
    townName: declare.townName,
    villageName: declare.villageName,
    attachments: declare.attachments || [],
    children: (declare.children || []).map((detail) => ({
      rowKey: `t_${detail.id}`,
      nodeType: 'detail' as const,
      code: detail.targetCode || '',
      title: detail.targetName || '',
      detailType: detail.detailType,
      amount: detail.amount,
      villageName: detail.regionName,
      remark: detail.remark || ''
    }))
  }))
)

/** 项目申报页签分页状态 */
const declarePageNum = ref(1)
const declarePageSize = ref(10)
/** 当前页的一级申报节点，明细随父节点一起展示 */
const pagedDeclareTree = computed<DeclareTreeRow[]>(() => {
  const start = (declarePageNum.value - 1) * declarePageSize.value
  return viewDeclareTree.value.slice(start, start + declarePageSize.value)
})

const handleDeclareSizeChange = () => {
  declarePageNum.value = 1
}

/** 申报查看弹窗「申报明细」页签分页状态 */
const detailPageNum = ref(1)
const detailPageSize = ref(10)
const detailTotal = computed(() => viewDeclare.value?.children?.length || 0)
const pagedDeclareDetails = computed<ApprovalDetailNode[]>(() => {
  const start = (detailPageNum.value - 1) * detailPageSize.value
  return (viewDeclare.value?.children || []).slice(start, start + detailPageSize.value)
})

const handleDetailSizeChange = () => {
  detailPageNum.value = 1
}

const viewTitle = computed(() => {
  if (viewMode.value === 'declare') return '申报详情'
  if (viewMode.value === 'detail') return '明细详情'
  return '项目详情'
})

const openView = async (row: DisplayRow) => {
  viewMode.value = row.nodeType
  viewTab.value = 'info'
  declareViewTab.value = 'info'
  declarePageNum.value = 1
  detailPageNum.value = 1
  viewApproval.value = null
  viewDeclare.value = null
  viewDetail.value = null
  viewAttachments.value = []
  if (row.nodeType === 'approval') {
    viewApproval.value = row.raw as ApprovalVO
  } else if (row.nodeType === 'declare') {
    viewDeclare.value = row.raw as ApprovalDeclareNode
  } else {
    viewDetail.value = row.raw as ApprovalDetailNode
  }
  viewVisible.value = true
  // 立项维度的查看需要同步加载附件，保证编辑上传后在查看弹窗中可见
  if (row.nodeType === 'approval' && viewApproval.value) {
    const res = await getApprovalAttachments(viewApproval.value.id)
    viewAttachments.value = res.data || []
  }
}

/** 查看弹窗内预览/下载附件：复用时效签名URL逻辑 */
const openViewAttachment = (row: ApprovalAttachmentVO, download = false) => {
  openAttachmentFile({ fileName: row.fileName || '', fileKey: row.fileKey, bucket: row.bucket }, download)
}

/* ============ 申报材料附件明细弹窗 ============ */
const declareAttachDialogVisible = ref(false)
const declareAttachDialogTitle = ref('申报材料附件')
const declareAttachDialogList = ref<ApprovalAttachmentVO[]>([])
/** 附件类型字典：立项资料附件用 li_xiang_fu_jian_lei_xing；明细附件来自申报模块，用 fu_jian_lei_xing */
const declareAttachDictType = ref('li_xiang_fu_jian_lei_xing')

/** 打开某条申报节点的附件明细弹窗 */
const openDeclareAttachDialog = (row: DeclareTreeRow) => {
  // 用申报编号+标题做弹窗标题，方便用户辨识当前查看哪条申报的附件
  const code = row.code || ''
  const title = row.title || ''
  declareAttachDialogTitle.value = `申报材料附件 — ${code} ${title}`.trim()
  declareAttachDialogList.value = row.attachments || []
  declareAttachDictType.value = 'li_xiang_fu_jian_lei_xing'
  declareAttachDialogVisible.value = true
}

/** 打开某条明细（农户/设施）节点的附件明细弹窗 */
const openDetailAttachDialog = (row: ApprovalDetailNode) => {
  // 明细用农户/设施名称+户号/编码做标题
  const name = row.targetName || ''
  const code = row.targetCode || ''
  declareAttachDialogTitle.value = `明细附件 — ${name} ${code}`.trim()
  declareAttachDialogList.value = row.attachments || []
  // 明细附件来自申报模块的农户/公建附件，字典使用 fu_jian_lei_xing
  declareAttachDictType.value = 'fu_jian_lei_xing'
  declareAttachDialogVisible.value = true
}

/* ============ 编辑弹窗 ============ */
interface AttachmentFileItem {
  id?: string
  fileName: string
  fileKey?: string
  bucket?: string
  fileSize?: number
}

interface AttachmentEditCard {
  attachmentType?: string
  remark?: string
  files: AttachmentFileItem[]
}

// 上传 action / headers（立项附件用 archive-formal 桶）
const fileUploadAction = '/api/file/upload'
const fileUploadHeaders = computed(() => {
  const token = localStorage.getItem('token') || ''
  return token ? { Authorization: `Bearer ${token}` } : {}
})

/** 附件访问：新窗口时效签名 URL 预览/下载 */
async function openAttachmentFile(file: { fileKey?: string; bucket?: string; fileName?: string }, download = false) {
  if (!file?.fileKey) return
  const bucket = file.bucket || 'archive-formal'
  const res = await getPresignUrl({ bucket, fileKey: file.fileKey, fileName: file.fileName, download })
  window.open(res.data as string, '_blank')
}

// ================== 立项编辑弹窗（与申报审核已通过页签新建立项弹窗完全一致） ==================
const approvalFormRef = ref<FormInstance>()
const approvalProjectTypeOpts = ref<any[]>([])
const approvalProjectCategoryOpts = ref<any[]>([])
const approvalAttachmentTypeOpts = ref<any[]>([])

const approvalRules: FormRules = {
  projectName: [{ required: true, message: '项目名称必填', trigger: 'blur' }],
  projectType: [{ required: true, message: '项目类型必填', trigger: 'change' }],
  projectCategory: [{ required: true, message: '项目类别必填', trigger: 'change' }],
  remark: [{ required: true, message: '建设依据必填', trigger: 'blur' }]
}

interface ApprovalRowRef {
  id: string
  businessCode: string
  title: string
  amount: number | null
  /** 本次选中的三级明细ID集合 */
  detailIds?: string[]
}

/** 一条立项附件卡片可包含多个文件，提交时展开为后端附件记录 */
interface ApprovalAttachmentCard {
  attachmentType: string
  remark: string
  files: ApprovalAttachmentItem[]
  uploading: number
}

const approvalDialog = reactive({
  visible: false,
  submitting: false,
  _approvalId: '' as string,
  declarationRows: [] as ApprovalRowRef[],
  form: {
    approvalCode: '',
    projectName: '',
    projectType: '',
    projectCategory: '',
    projectSource: '',
    budget: null as number | null,
    leader: '',
    applyBy: '',
    remark: '',
    establishDate: '',
    townCode: '',
    townName: '',
    attachments: [] as ApprovalAttachmentCard[]
  }
})

function addApprovalAttachment() {
  approvalDialog.form.attachments.push({ attachmentType: '', remark: '', files: [], uploading: 0 })
}

function removeApprovalDecl(idx: number) {
  approvalDialog.declarationRows.splice(idx, 1)
}

// ========== 明细选择弹窗（在已选申报单卡片上"选明细"按钮） ==========
const detailPickDialog = reactive({
  visible: false,
  loading: false,
  rowIdx: -1,
  rowRef: null as ApprovalRowRef | null,
  allDetails: [] as any[],
  pickedIds: [] as string[],
  _pickTableRef: null as any
})
const detailPickTableRef = ref<any>(null)

async function openDetailPicker(idx: number) {
  const rowRef = approvalDialog.declarationRows[idx]
  if (!rowRef?.id) { ElMessage.warning('申报单 ID 缺失，无法选明细'); return }
  detailPickDialog.rowIdx = idx
  detailPickDialog.rowRef = rowRef
  detailPickDialog.loading = true
  detailPickDialog.visible = true
  try {
    const res: any = await getDeclarationDetail(rowRef.id)
    const d = res?.data
    const households: any[] = (d?.households || []).filter((h) => h.auditStatus === 'approved')
    const facilities: any[] = (d?.facilities || []).filter((f) => f.auditStatus === 'approved')
    detailPickDialog.allDetails = [
      ...households.map((h) => ({
        ...h,
        _pickKey: 'h-' + h.id,
        _pickKind: 'household',
        _pickName: h.snapshotHeadName || `农户#${h.id}`
      })),
      ...facilities.map((f) => ({
        ...f,
        _pickKey: 'f-' + f.id,
        _pickKind: 'public_facility',
        _pickName: f.snapshotFacilityName || `公建#${f.id}`
      }))
    ]
    // 初始勾选 = 已保存的 detailIds 全部匹配上
    const existingKeys = new Set((rowRef.detailIds || []).map((did) => {
      const hitHousehold = households.find((h) => String(h.id) === String(did))
      if (hitHousehold) return 'h-' + hitHousehold.id
      const hitFacility = facilities.find((f) => String(f.id) === String(did))
      if (hitFacility) return 'f-' + hitFacility.id
      return null
    }).filter((k): k is string => !!k))
    detailPickDialog.pickedIds = [...existingKeys]
    nextTick(() => {
      const t = detailPickTableRef.value
      if (t) {
        t.clearSelection()
        detailPickDialog.allDetails.forEach((r: any) => {
          if (existingKeys.has(r._pickKey)) t.toggleRowSelection(r, true)
        })
      }
    })
  } catch {
    ElMessage.error('加载明细失败，请重试')
    detailPickDialog.visible = false
  } finally {
    detailPickDialog.loading = false
  }
}
function detailPickCheckAll() {
  const t = detailPickTableRef.value
  if (t) {
    t.clearSelection()
    detailPickDialog.allDetails.forEach((r: any) => t.toggleRowSelection(r, true))
  }
}
function detailPickClearAll() {
  const t = detailPickTableRef.value
  if (t) t.clearSelection()
}
function confirmDetailPick() {
  const rowRef = detailPickDialog.rowRef
  if (!rowRef) { detailPickDialog.visible = false; return }
  const pickedDetailIds = detailPickDialog.allDetails
    .filter((r: any) => detailPickDialog.pickedIds.includes(r._pickKey))
    .map((r: any) => String(r.id))
  rowRef.detailIds = pickedDetailIds
  detailPickDialog.visible = false
  ElMessage.success(`已更新：${pickedDetailIds.length} 条明细`)
}

// ========== 选单弹窗（从已通过的申报单里选关联申报单 / 明细） ==========
const pickDialog = reactive({
  visible: false,
  loading: false,
  data: [] as any[],
  total: 0,
  selected: [] as any[],
  query: { pageNum: 1, pageSize: 10, title: '', townCode: '' }
})
const pickTableRef = ref<any>(null)
const townOptions = ref<Array<{ code: string; name: string }>>([])

/** 从 approvalDialog.declarationRows 里提取已关联明细ID Set → 回填默认勾选 */
const alreadyPickedDetailIds = computed(() => {
  const s = new Set<string>()
  for (const r of approvalDialog.declarationRows) {
    for (const did of (r.detailIds || [])) s.add(String(did))
  }
  return s
})

const pickTreeData = computed<any[]>(() => {
  return pickDialog.data.map((p: any) => {
    const node: any = { ...p, _pickKind: 'decl', _pickKey: 'decl-' + p.id }
    const children: any[] = []
    if (p.declarationCategory === '1' && (p.households?.length || p.householdsDetails?.length)) {
      const list = p.households || p.householdsDetails || []
      for (const h of list) {
        if (String(h.auditStatus) !== 'approved') continue
        children.push({ ...h, _pickKind: 'household', _pickKey: 'h-' + h.id, _pickName: h.snapshotHeadName || `农户#${h.id}`, _parentId: String(p.id) })
      }
    } else if (p.declarationCategory === '2' && (p.facilities?.length || p.facilitiesDetails?.length)) {
      const list = p.facilities || p.facilitiesDetails || []
      for (const f of list) {
        if (String(f.auditStatus) !== 'approved') continue
        children.push({ ...f, _pickKind: 'public_facility', _pickKey: 'f-' + f.id, _pickName: f.snapshotFacilityName || `公建#${f.id}`, _parentId: String(p.id) })
      }
    }
    node._children = children
    return node
  })
})

function isPickRowSelectable(_row: any) { return true }

/** 强制注入的"已关联"父申报单行底色高亮，方便用户一眼认出、决定要不要取消勾选 */
function pickRowClassName({ row }: { row: any }) {
  if (row?._pickKind === 'decl' && row?._forced) return 'pick-forced-row'
  return ''
}

function openApprovalDeclPicker() {
  pickDialog.visible = true
  pickDialog.query.pageNum = 1
  pickDialog.query.pageSize = 10
  pickDialog.query.title = ''
  pickDialog.query.townCode = ''
  pickDialog.selected = []
  if (townOptions.value.length === 0) {
    getRegionList().then((r: any) => {
      townOptions.value = (r?.data || []).map((v: any) => ({ code: v.code || v.regionCode, name: v.name || v.regionName }))
    }).catch(() => { /* noop */ })
  }
  loadPickDeclarations()
}
function resetPickQuery() {
  pickDialog.query.title = ''
  pickDialog.query.townCode = ''
  pickDialog.query.pageNum = 1
  loadPickDeclarations()
}

async function loadPickDeclarations() {
  pickDialog.loading = true
  try {
    const params: any = { pageNum: pickDialog.query.pageNum, pageSize: pickDialog.query.pageSize, status: 'approved' }
    if (pickDialog.query.title?.trim()) params.title = pickDialog.query.title.trim()
    if (pickDialog.query.townCode) params.townCode = pickDialog.query.townCode
    const res: any = await getReceivedDeclarationPage(params)
    const pageRecords: any[] = (res.data?.records as any) || []
    pickDialog.total = res.data?.total || 0

    // ========== 关键：把本立项已关联的父申报单强制并入 pickDialog.data 头部 ==========
    // 原因：分页接口只能返回已通过列表的某一页；如果已关联的某个申报单在别的页，
    // 用户根本看不到 → 没法取消勾选移除。这里用 approvalDialog.declarationRows 做兜底。
    const byPageId = new Map<string, any>()
    for (const p of pageRecords) byPageId.set(String(p.id), p)
    const forcedParents: any[] = []
    for (const row of approvalDialog.declarationRows) {
      const did = String(row.id || '')
      if (!did || byPageId.has(did)) continue
      // approvalDialog.declarationRows 里只有 businessCode/title/amount 这些摘要字段，
      // 这里先构造最小可用的占位对象，后面再统一拉完整明细。
      forcedParents.push({
        id: did,
        businessCode: row.businessCode,
        title: row.title,
        amount: row.amount,
        declarationCategory: '',  // 稍后拉 detail 后会补
        declarationType: '',
        townCode: '',
        townName: '',
        _forced: true  // 标记，用于 UI 高亮提示这是"已关联"的
      })
    }
    pickDialog.data = [...forcedParents, ...pageRecords]

    // ========== 统一拉完整明细（包含强制注入的） ==========
    const detailResults = await Promise.allSettled(
      pickDialog.data.map((d: any) => getDeclarationDetail(String(d.id)))
    )
    pickDialog.data.forEach((p: any, idx: number) => {
      const r: any = detailResults[idx]
      if (r.status === 'fulfilled' && r.value?.data) {
        const dd = r.value.data
        // 强制注入的占位对象需要从 detail 里补齐 declarationCategory
        if (!p.declarationCategory) p.declarationCategory = dd.declarationCategory || ''
        if (!p.title) p.title = dd.title || ''
        if (p.amount == null) p.amount = dd.amount
        if (!p.townCode) p.townCode = dd.townCode || dd.regionCode || ''
        if (!p.townName) p.townName = dd.townName || dd.regionName || ''
        if (p.declarationCategory === '1') p.households = dd.households || []
        else if (p.declarationCategory === '2') p.facilities = dd.facilities || []
      }
    })

    // ========== 默认回填已关联明细（只勾子行，不勾父行避免误伤） ==========
    nextTick(() => {
      const t = pickTableRef.value
      if (!t) return
      t.clearSelection()
      for (const p of pickTreeData.value) {
        if (p._children?.length) {
          for (const c of p._children) {
            if (alreadyPickedDetailIds.value.has(String(c.id))) t.toggleRowSelection(c, true)
          }
        }
      }
      pickDialog.selected = t.getSelectionRows?.() || []
    })
  } finally {
    pickDialog.loading = false
  }
}

function onPickSelectionChange(rows: any[]) {
  pickDialog.selected = rows
}

async function confirmAddPickedDecls() {
  pickDialog.loading = true
  try {
    const grouped = new Map<string, { parentRow: any; pickedDetailIds: string[]; hasPickedAnyDetail: boolean; pickWhole: boolean }>()
    const picked = pickDialog.selected as any[]
    for (const row of picked) {
      if (row._pickKind === 'decl') {
        const parentId = String(row.id)
        if (!grouped.has(parentId)) grouped.set(parentId, { parentRow: row, pickedDetailIds: [], hasPickedAnyDetail: false, pickWhole: true })
        else grouped.get(parentId)!.pickWhole = true
      } else {
        const parentId = String(row._parentId || '')
        if (!parentId) continue
        if (!grouped.has(parentId)) grouped.set(parentId, { parentRow: pickTreeData.value.find((p: any) => String(p._pickKey) === 'decl-' + parentId) || null, pickedDetailIds: [], hasPickedAnyDetail: true, pickWhole: false })
        const bucket = grouped.get(parentId)!
        bucket.hasPickedAnyDetail = true
        bucket.pickedDetailIds.push(String(row.id))
      }
    }

    const tasks = Array.from(grouped.entries()).map(async ([parentId, bucket]) => {
      const detailRes: any = await getDeclarationDetail(parentId)
      const d = detailRes?.data
      const households: any[] = (d?.households || []).filter((h: any) => h.auditStatus === 'approved')
      const facilities: any[] = (d?.facilities || []).filter((f: any) => f.auditStatus === 'approved')
      const allApprovedIds = [...households.map((h: any) => String(h.id)), ...facilities.map((f: any) => String(f.id))]
      let finalDetailIds: string[]
      if (bucket.hasPickedAnyDetail) finalDetailIds = bucket.pickedDetailIds.filter((did) => allApprovedIds.includes(did))
      else finalDetailIds = allApprovedIds
      let parentRow = bucket.parentRow
      if (!parentRow) parentRow = pickDialog.data.find((p: any) => String(p.id) === parentId)
      if (!parentRow) return null
      return { parentRow, finalDetailIds }
    })
    const results = await Promise.allSettled(tasks)

    const newRows: ApprovalRowRef[] = []
    for (const r of results) {
      if (r.status !== 'fulfilled' || !r.value) continue
      const item = r.value as any
      newRows.push({
        id: String(item.parentRow.id),
        businessCode: item.parentRow.businessCode || '',
        title: item.parentRow.title || '',
        amount: typeof item.parentRow.amount === 'number' ? item.parentRow.amount : null,
        detailIds: item.finalDetailIds
      })
    }
    approvalDialog.declarationRows = newRows

    pickDialog.visible = false
    const detailTotal = newRows.reduce((s, r) => s + (r.detailIds?.length || 0), 0)
    ElMessage.success(`已更新关联申报单：${newRows.length} 条，${detailTotal} 条明细`)

    // 自动带出所属乡镇
    const existingTown = approvalDialog.form.townCode
    const newTowns = new Set<string>()
    for (const p of pickDialog.data) {
      const pid = String((p as any).id)
      if (!newRows.some((r) => r.id === pid)) continue
      newTowns.add(String((p as any).townCode || ''))
    }
    if (!existingTown && newTowns.size === 1) {
      const firstParent = pickDialog.data.find((p: any) => newRows.some((r) => r.id === String((p as any).id))) as any
      if (firstParent) {
        approvalDialog.form.townCode = String(firstParent.townCode || '')
        approvalDialog.form.townName = String(firstParent.townName || '')
      }
    }
  } catch {
    ElMessage.error('拉取明细失败，请重试')
  } finally {
    pickDialog.loading = false
  }
}

// ========== 立项附件上传 ==========
function beforeApprovalAttUpload(file: File, row: ApprovalAttachmentCard) {
  if (file.size > 50 * 1024 * 1024) { ElMessage.warning('单个附件不能超过 50MB'); return false }
  row.uploading += 1
  return true
}
function onApprovalAttUploadSuccess(res: any, row: ApprovalAttachmentCard) {
  row.uploading = Math.max(0, row.uploading - 1)
  if (res?.code !== 200 || !res?.data) { ElMessage.error(res?.msg || '上传失败'); return }
  row.files.push({ fileKey: res.data.fileKey, bucket: res.data.bucket || 'archive-formal', fileName: res.data.fileName || res.data.originalName || '', fileSize: res.data.fileSize })
  ElMessage.success('上传成功')
}
function onApprovalAttUploadError(err: any, row: ApprovalAttachmentCard) {
  row.uploading = Math.max(0, row.uploading - 1)
  ElMessage.error('上传失败：' + (err?.message || '请重试'))
}
function removeApprovalAttachmentFile(row: ApprovalAttachmentCard, fileIdx: number) {
  row.files.splice(fileIdx, 1)
}

// ========== 打开编辑弹窗：从后端 ApprovalVO 回填到 approvalDialog ==========
async function openEdit(row: DisplayRow) {
  const approval = row.raw as ApprovalVO
  // 准备字典（懒加载）
  if (approvalProjectTypeOpts.value.length === 0) getDictByType('xiang_mu_lei_xing').then((r: any) => { approvalProjectTypeOpts.value = r?.data || [] })
  if (approvalProjectCategoryOpts.value.length === 0) getDictByType('xiang_mu_lei_bie').then((r: any) => { approvalProjectCategoryOpts.value = r?.data || [] })
  if (approvalAttachmentTypeOpts.value.length === 0) getDictByType('li_xiang_fu_jian_lei_xing').then((r: any) => { approvalAttachmentTypeOpts.value = r?.data || [] })

  approvalDialog._approvalId = approval.id
  approvalDialog.form.approvalCode = approval.approvalCode ?? ''
  approvalDialog.form.projectName = approval.projectName
  approvalDialog.form.projectType = approval.projectType ?? ''
  approvalDialog.form.projectCategory = approval.projectCategory ?? ''
  approvalDialog.form.projectSource = approval.projectSource ?? ''
  approvalDialog.form.budget = approval.budget ?? null
  approvalDialog.form.leader = approval.leader ?? ''
  approvalDialog.form.applyBy = approval.applyBy ?? ''
  approvalDialog.form.remark = approval.remark ?? ''
  approvalDialog.form.townCode = approval.regionCode ?? ''
  approvalDialog.form.townName = approval.regionName ?? ''
  approvalDialog.form.establishDate = ''
  approvalDialog.form.attachments = []

  // 关联申报单：从 ApprovalVO.children 提取
  approvalDialog.declarationRows = (approval.children || []).map((node: ApprovalDeclareNode) => ({
    id: String(node.declarationId || node.id),
    businessCode: node.declareCode || '',
    title: node.declareName,
    amount: node.budget ?? null,
    detailIds: (node.children || []).map((d: ApprovalDetailNode) => String(d.id))
  }))

  // 附件：拉后端 + 按 (type + remark) 分组 → ApprovalAttachmentCard[]
  const attRes = await getApprovalAttachments(approval.id)
  const cardMap = new Map<string, ApprovalAttachmentCard>()
  for (const item of (attRes.data || []).filter((a: ApprovalAttachmentVO) => !a.declareId)) {
    const key = `${item.attachmentType ?? ''}|${item.remark ?? ''}`
    let card = cardMap.get(key)
    if (!card) {
      card = { attachmentType: item.attachmentType ?? '', remark: item.remark ?? '', files: [], uploading: 0 }
      cardMap.set(key, card)
      approvalDialog.form.attachments.push(card)
    }
    if (item.fileName) {
      // 已有的后端附件 id 保留（放在 ApprovalAttachmentItem 里走 updateApproval 的 attachments 数组会自动带上 id）
      card.files.push({ id: item.id, fileKey: item.fileKey!, bucket: item.bucket!, fileName: item.fileName!, fileSize: item.fileSize })
    }
  }

  pickDialog.visible = false
  detailPickDialog.visible = false
  approvalDialog.visible = true
  nextTick(() => approvalFormRef.value?.clearValidate())
}

// ========== 保存编辑 ==========
async function handleSubmitEdit() {
  if (!approvalFormRef.value) return
  const valid = await approvalFormRef.value.validate().catch(() => false)
  if (!valid) return
  if (approvalDialog.declarationRows.length === 0) { ElMessage.warning('至少要有一条关联申报单'); return }
  if (approvalDialog.form.attachments.some((a) => a.uploading > 0)) { ElMessage.warning('附件正在上传，请等待全部文件上传完成'); return }
  if (approvalDialog.form.attachments.some((a) => a.attachmentType && a.files.length === 0)) { ElMessage.warning('附件行已选类型但未上传文件，请补传或删除该行'); return }

  const detailTotal = approvalDialog.declarationRows.reduce((sum, r) => sum + (r.detailIds?.length || 0), 0)
  try {
    await ElMessageBox.confirm(
      `确认保存立项「${approvalDialog.form.projectName}」？\n本次关联 ${approvalDialog.declarationRows.length} 条申报单、${detailTotal} 条明细。`,
      '保存确认',
      { type: 'warning', confirmButtonText: '确认保存', cancelButtonText: '取消' }
    )
  } catch { return }

  approvalDialog.submitting = true
  try {
    // 1) 附件从 ApprovalAttachmentCard[] 展开成后端格式
    const attachments = approvalDialog.form.attachments.flatMap((card) =>
      card.files.map((file) => ({
        id: (file as any).id,   // 已存在的后端附件 id，没有就是 undefined（新增）
        attachmentType: card.attachmentType,
        fileName: file.fileName,
        fileKey: file.fileKey,
        bucket: file.bucket,
        fileSize: file.fileSize,
        remark: card.remark
      }))
    )
    // 2) 申报单变化：后端 updateApproval 只收 addDeclarations / removeDeclarationIds
    //    已有关联但明细没变化的不用提交；明细变了的也走 addDeclarations 全量覆盖（后端会 upsert）
    //    为简化，这里把全部 declarationRows 都当成 "新增覆盖" 提交（后端 upsert 幂等）
    const addDeclarations = approvalDialog.declarationRows.map((r) => ({
      declarationId: r.id,
      detailIds: r.detailIds ? [...r.detailIds] : undefined
    }))

    const payload: any = {
      id: approvalDialog._approvalId,
      projectName: approvalDialog.form.projectName,
      projectType: approvalDialog.form.projectType || undefined,
      projectCategory: approvalDialog.form.projectCategory || undefined,
      projectSource: approvalDialog.form.projectSource || undefined,
      budget: approvalDialog.form.budget,
      leader: approvalDialog.form.leader || undefined,
      applyBy: approvalDialog.form.applyBy || undefined,
      remark: approvalDialog.form.remark || undefined,
      attachments,
      addDeclarations
    }
    await updateApproval(payload)
    ElMessage.success('保存成功')
    approvalDialog.visible = false
    loadData()
  } catch { /* axios 拦截器已处理 */ }
  finally { approvalDialog.submitting = false }
}

/* ============ 通过 / 驳回 / 退回 ============ */
const handleApprove = async (row: DisplayRow) => {
  const approval = row.raw as ApprovalVO
  await ElMessageBox.confirm(`确认通过「${approval.projectName}」？`, '审核通过', { type: 'warning' })
  await approveApproval(approval.id)
  ElMessage.success('审核通过')
  loadData()
}

const handleReject = async (row: DisplayRow) => {
  const approval = row.raw as ApprovalVO
  await ElMessageBox.confirm(`确认驳回「${approval.projectName}」？`, '审核驳回', { type: 'warning' })
  await rejectApproval(approval.id)
  ElMessage.success('已驳回')
  loadData()
}

const handleReturn = async (row: DisplayRow) => {
  const approval = row.raw as ApprovalVO
  await ElMessageBox.confirm(`确认将「${approval.projectName}」退回至待审核？`, '退回', { type: 'warning' })
  await returnApproval(approval.id)
  ElMessage.success('已退回待审核')
  loadData()
}

onMounted(async () => {
  await loadDicts()
  await loadData()
})
</script>

<style scoped>
.approval-page {
  /* 顶部不再留白，筛选卡片紧贴内容区上沿 */
  padding: 0 16px 16px;
}

.query-card {
  margin-bottom: 12px;
}

/* 筛选项与查询/刷新按钮强制同一行，控件按剩余宽度自适应 */
.query-form {
  display: flex;
  flex-wrap: nowrap;
  align-items: center;
}

.query-form :deep(.el-form-item) {
  flex: 1 1 0;
  min-width: 0;
  margin-right: 16px;
  margin-bottom: 0;
}

.query-form :deep(.el-form-item__content) {
  flex: 1;
  min-width: 0;
}

.query-form :deep(.el-input),
.query-form :deep(.el-select),
.query-form :deep(.el-date-editor) {
  width: 100%;
}

/* 日期范围选择器需要更宽的展示空间 */
.query-form :deep(.query-item--date) {
  flex: 1.6 1 0;
}

/* 操作按钮组不参与拉伸 */
.query-form :deep(.query-item--actions) {
  flex: 0 0 auto;
  margin-right: 0;
}

.approval-table {
  margin-top: 4px;
}

/* 表头首列与层级文字起点对齐（单元格 12px + 展开按钮 20px） */
.approval-table :deep(.el-table__header th:first-child .cell) {
  padding-left: 32px;
}

/* 项目编号行容器：图标 + 编号强制同一行，禁止换行 */
.approval-code-line {
  display: inline-flex;
  align-items: center;
  flex-wrap: nowrap;
  white-space: nowrap;
  width: 100%;
  min-width: 0;
}

.approval-code-line .tree-toggle {
  flex-shrink: 0;
  margin-right: 8px;
}
.approval-code-line .detail-type-icon {
  flex-shrink: 0;
  margin-right: 6px;
}

.approval-code-line .tree-code {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 展开箭头：一级黑色、二级与"查看"按钮同为主题蓝 */
.tree-toggle {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  vertical-align: middle;
  cursor: pointer;
  color: #000000;
  font-weight: 700;
}

.tree-toggle--declare {
  /* 与 el-button type="primary" 的链接按钮保持同色 */
  color: var(--el-color-primary, #22619e);
  /* 二级行的箭头与文字整体右移，形成层级错位 */
  margin-left: 15px;
}

/* 三级行的箭头保持与二级同样的基准偏移，保证层级相对缩进不变 */
.tree-toggle--detail {
  margin-left: 15px;
}

.tree-toggle .el-icon {
  font-size: 14px;
  transition: transform 0.2s;
}

/* 图标为填充路径，描边叠加当前色实现加粗效果 */
.tree-toggle .el-icon svg {
  stroke: currentColor;
  stroke-width: 3;
  stroke-linejoin: round;
}

.tree-toggle .el-icon.is-expanded {
  transform: rotate(90deg);
}

.tree-code {
  display: inline-block;
  vertical-align: middle;
  white-space: nowrap;
}

/* 三级明细（农户/设施）在二级基础上向右错位展示 */
.tree-code--detail {
  padding-left: 6px;
}

/* 三级明细行：浅蓝左条 + 12px 常规字 + 浅灰文字色 */
.approval-table :deep(.approval-detail-row) {
  font-size: 12px;
  font-weight: 400;
  color: #6b7c8c;
}

.approval-table :deep(.approval-detail-row > td:first-child) {
  box-shadow: inset 4px 0 0 #b3d4ef;
}

/* 一级项目行：深蓝左条 + 14px 加粗 + 近黑文字色 */
.approval-table :deep(.approval-row-l1) {
  font-size: 14px;
  font-weight: 600;
  color: #1f2d3d;
}

.approval-table :deep(.approval-row-l1 > td:first-child) {
  box-shadow: inset 4px 0 0 #22619e;
}

/* 二级申报行：中蓝左条 + 13px 半粗 + 中灰文字色 */
.approval-table :deep(.approval-row-l2) {
  font-size: 13px;
  font-weight: 500;
  color: #3a4a5a;
}

.approval-table :deep(.approval-row-l2 > td:first-child) {
  box-shadow: inset 4px 0 0 #5a9bd8;
}

/* 可展开行整行可点击：鼠标悬浮显示手型 */
.approval-table :deep(.approval-row-expandable) {
  cursor: pointer;
}

.approval-table :deep(.approval-row-expandable:hover > td) {
  background-color: var(--el-fill-color-light, #f5f7fa);
}

/* 查看弹窗中的明细行（表格为 small 尺寸）字号再小一号 */
.declare-tree-table :deep(.approval-detail-row) {
  font-size: 11px;
}

/* 查看弹窗「项目申报」页签分页器 */
.declare-pagination {
  margin-top: 12px;
  justify-content: flex-end;
}

/* 查看弹窗「项目申报」页签：表头字体黑色 + 明细行/图标字号提升 */
:deep(.declare-pane) .declare-tree-table .el-table__header th .cell {
  color: #000;
}
:deep(.declare-pane) .declare-tree-table :deep(.approval-detail-row) {
  font-size: 13px;
}
:deep(.declare-pane) .declare-tree-table .detail-type-icon {
  font-size: 13px;
  width: 20px;
  height: 20px;
}
/* 附件区域字体保持小一号，避免多附件时占高过多 */
:deep(.declare-pane) .attachment-file-cell,
:deep(.declare-pane) .attachment-type-label,
:deep(.declare-pane) .attachment-file-name,
:deep(.declare-pane) .declare-no-attachment-text {
  font-size: 11px;
}
:deep(.declare-pane) .attachment-file-download {
  font-size: 11px;
}

/* 明细编号行：图标与编号同一行显示，不换行 */
.detail-code-line {
  display: inline-flex;
  align-items: center;
  flex-wrap: nowrap;
  white-space: nowrap;
  vertical-align: middle;
  /* 不强制撑满，让 Element Plus 内置树形展开箭头 + 缩进 与本容器共存于同一行 */
  width: auto;
  max-width: 100%;
}

/* 查看弹窗 declare-tree-table：Element Plus 自动处理层级缩进和展开箭头，我们只处理图标+编号同行 */
.declare-tree-table .detail-code-line {
  flex: 1 1 auto;
  min-width: 0;
}

.detail-code-line .tree-code {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.detail-code-line .detail-type-icon {
  flex-shrink: 0;
  margin-right: 6px;
}

/* 三级明细类型图标：农户为浅蓝头像、公共基础设施为浅橙设施图标 */
.detail-type-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  vertical-align: middle;
  font-size: 11px;
}

.detail-type-icon--household {
  background: #eef4fb;
  color: #22619e;
}

.detail-type-icon--facility {
  background: #fdf6ec;
  color: #e6a23c;
}

/* 二级申报节点：纯蓝色文件夹小图标，不使用圆形背景 */
.detail-type-icon--folder {
  width: 16px;
  height: 16px;
  border-radius: 0;
  background: transparent;
  color: var(--el-color-primary, #22619e);
  font-size: 14px;
}

.action-buttons {
  display: flex;
  flex-wrap: wrap;
  gap: 2px;
}

.pagination {
  margin-top: 16px;
  justify-content: flex-end;
}

.declare-block {
  margin-bottom: 16px;
}

.declare-title {
  font-weight: 600;
  margin-bottom: 8px;
  color: #303133;
}

.declare-desc {
  margin-bottom: 8px;
}

/* ============ 立项弹窗：关联申报单 / 立项资料附件（卡片式） ============ */
.approval-section { width: 100%; }
.approval-section .section-head {
  display: flex; justify-content: space-between; align-items: center;
  margin-bottom: 10px; padding-bottom: 6px;
  border-bottom: 1px dashed #ebeef5;
}
.approval-section .section-title {
  font-size: 13px; font-weight: 600; color: #606266; letter-spacing: 1px;
}
.approval-section .section-empty {
  color: #909399; font-size: 12px; padding: 6px 0 10px;
}

/* 关联申报单卡片：横向一行 */
.decl-card {
  display: flex; align-items: center; gap: 10px;
  border: 1px solid #ebeef5; border-radius: 6px;
  padding: 8px 10px; margin-bottom: 8px; background: #fafbfc;
}
.decl-no { width: 48px; text-align: center; color: #22619e; font-weight: 600; }
.decl-code { width: 130px; }
.decl-title { flex: 1; min-width: 0; }
.decl-amount { width: 120px; text-align: right; color: #d4380d; font-weight: 600; }

/* 立项资料附件卡片 */
.att-card {
  border: 1px solid #ebeef5; border-radius: 6px;
  margin-bottom: 10px; background: #fff; overflow: hidden;
}
.att-card-head {
  display: flex; align-items: center; gap: 8px;
  padding: 8px 12px; background: #f5f7fa;
  border-bottom: 1px solid #ebeef5;
}
.att-card-index {
  display: inline-flex; align-items: center; justify-content: center;
  width: 20px; height: 20px; border-radius: 50%;
  background: #22619e; color: #fff; font-size: 12px; font-weight: 600;
}
.att-card-title { flex: 1; font-size: 13px; font-weight: 600; color: #303133; }
.att-card-body {
  padding: 14px 14px 2px;
  display: grid; grid-template-columns: 1fr 1.1fr 1fr; gap: 10px 20px;
}
.att-card-body .att-field { margin-bottom: 10px; }
.att-card-body :deep(.el-form-item__label) { font-size: 13px; }
.att-field-upload :deep(.el-form-item__content) { flex-wrap: wrap; }
.att-uploading { margin-left: 8px; font-size: 12px; color: #909399; }
.att-file-list {
  width: 100%; margin-top: 8px; display: flex; flex-direction: column; gap: 4px;
  max-height: 120px; overflow-y: auto;
}
.att-file-item { display: flex; align-items: center; gap: 4px; min-width: 0; }
.att-fname {
  min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
  font-size: 12px; color: #67c23a;
}
.att-file-remove { margin-left: auto; flex: none; color: #f56c6c; cursor: pointer; }

/* ============ 选已通过申报单弹窗 ============ */
.pick-query-bar {
  display: flex; align-items: center; gap: 10px;
  margin-bottom: 12px; flex-wrap: wrap;
}
.pick-pagination {
  display: flex; align-items: center; justify-content: space-between;
  margin-top: 10px;
}
.pick-selected-hint {
  font-size: 12px; color: #409eff;
}
/* 强制注入的"已关联"父申报单行底色，区别于分页接口返回的 */
.pick-forced-row {
  background: #ecf5ff !important;
}
.pick-forced-row td {
  background: #ecf5ff !important;
}

/* ============ 明细选择弹窗 ============ */
.detail-pick-head {
  display: flex; align-items: center; gap: 8px;
  padding: 8px 12px; background: #f5f7fa;
  border-radius: 4px; margin-bottom: 12px;
  font-size: 13px; color: #606266;
}

/* 查看弹窗：文件名点击预览 + 后置下载箭头 */
.attachment-file-cell {
  display: flex;
  align-items: center;
  min-width: 0;
}

/* 申报材料附件为空时的提示 */
.declare-no-attachment-text {
  color: #909399;
  font-size: 12px;
}

/* 申报材料附件：表格中展示蓝色文字链接按钮 "附件 (N)" */
.declare-attach-btn {
  font-size: 14px;
}

/* 附件类型标签：显示在文件名前，避免挤压文件名 */
.attachment-type-label {
  flex: none;
  color: #606266;
}

.attachment-file-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: #22619e;
  cursor: pointer;
}

.attachment-file-name:hover {
  text-decoration: underline;
}

.attachment-file-download {
  flex: none;
  margin-left: 4px;
  font-size: 14px;
  color: #22619e;
  cursor: pointer;
}

.attachment-file-download:hover {
  color: #22619e;
}

/* 页签右侧的数量徽标 */
.tab-count {
  margin-left: 2px;
  font-size: 12px;
  color: #909399;
  font-weight: normal;
}
</style>

<style>
/* 查看弹窗固定高度：弹窗被 teleport 到 body，需使用非 scoped 样式；
   内容区独立滚动，避免树形展开/收起导致弹窗高度跳动 */
.approval-view-dialog {
  height: 80vh;
  margin-top: 8vh;
  margin-bottom: 0;
  display: flex;
  flex-direction: column;
}

.approval-view-dialog .el-dialog__header,
.approval-view-dialog .el-dialog__footer {
  flex: none;
}

.approval-view-dialog .el-dialog__body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
}

/* 编辑立项弹窗：隐藏 el-row 栅格负边距在底部产生的横向滚动条 */
.approval-edit-dialog .el-dialog__body {
  overflow-x: hidden !important;
}
</style>
