<template>
  <div class="acceptance-page">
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
          <el-select v-model="queryForm.projectSource" placeholder="全部" clearable>
            <el-option
              v-for="item in dictOptions('xiang_mu_lei_xing')"
              :key="item.dictValue"
              :label="item.dictLabel"
              :value="item.dictValue"
            />
          </el-select>
        </el-form-item>
        <el-form-item class="query-item--actions">
          <el-button type="primary" icon="Search" @click="handleQuery">查询</el-button>
          <el-button icon="Refresh" @click="handleReset">刷新</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 树形列表区 -->
    <el-card shadow="never" class="list-card">
      <el-table
        v-loading="loading"
        :data="visibleRows"
        row-key="rowKey"
        border
        stripe
        class="acceptance-table"
        :row-class-name="rowClassName"
        @row-click="handleRowClick"
      >
        <el-table-column label="项目编号" width="145">
          <template #default="{ row }">
            <span class="approval-code-line">
              <span
                v-if="row.hasChildren"
                class="tree-toggle"
                :class="{ 'tree-toggle--declare': row.nodeType === 'declare' }"
                :title="expandedKeys.has(row.rowKey) ? '收起' : '展开'"
                @click.stop="toggleRow(row.rowKey)"
              >
                <el-icon :class="{ 'is-expanded': expandedKeys.has(row.rowKey) }">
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
                <svg xmlns="http://www.w3.org/2000/svg" width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="#22619e" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m6 14 1.45-2.9A2 2 0 0 1 9.24 10H20a2 2 0 0 1 1.94 2.5l-1.55 6a2 2 0 0 1-1.94 1.5H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h3.9a2 2 0 0 1 1.69.9l.81 1.2a2 2 0 0 0 1.67.9H18a2 2 0 0 1 2 2v2"/></svg>
              </el-icon>
              <el-icon
                v-if="row.nodeType === 'detail'"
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
        <el-table-column prop="name" label="项目名称" min-width="140" show-overflow-tooltip />
        <el-table-column prop="category" label="项目类别" width="85" show-overflow-tooltip />
        <el-table-column prop="type" label="项目类型" width="85" show-overflow-tooltip />
        <el-table-column label="验收状态" width="92">
          <template #default="{ row }">
            <el-tag
              v-if="row.acceptStatus === 'ACCEPTED'"
              type="success"
              size="small"
            >已验收</el-tag>
            <el-tag
              v-else-if="row.acceptStatus === 'REJECTED'"
              type="danger"
              size="small"
            >未通过</el-tag>
            <el-tag v-else type="warning" size="small">待验收</el-tag>
          </template>
        </el-table-column>
        <!-- 施工状态：与施工管理状态列同源（状态标签 + 进度条 + 分子/分母） -->
        <el-table-column label="施工状态" width="155">
          <template #default="{ row }">
            <div class="status-cell">
              <span class="status-tag" :class="`status-tag--${row.buildStatus}`">
                {{ buildStatusLabel(row.buildStatus) }}
              </span>
              <el-progress
                class="status-progress"
                :percentage="row.buildPercent || 0"
                :stroke-width="6"
                :show-text="false"
                :color="buildProgressColor(row.buildStatus)"
              />
              <span class="status-fraction">{{ row.buildNumerator || 0 }}/{{ row.totalCount || 0 }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="200" fixed="right">
          <template #default="{ row }">
            <div class="action-buttons">
              <el-button link type="primary" @click.stop="openView(row)">查看</el-button>
              <!-- 一级项目 / 二级申报：每级只维护自己的验收状态；施工中 / 未开工禁用并提示
                   按钮配色：一级绿色（success），二级橙色（warning） -->
              <el-tooltip
                v-if="row.nodeType !== 'detail' && row.acceptStatus !== 'ACCEPTED'"
                :content="acceptDisabledTip(row)"
                :disabled="!acceptDisabledTip(row)"
                placement="top"
              >
                <span class="accept-btn-wrap">
                  <el-button
                    link
                    :type="row.nodeType === 'project' ? 'success' : 'warning'"
                    :disabled="!!acceptDisabledTip(row)"
                    @click.stop="openAcceptForm(row)"
                  >验收</el-button>
                </span>
              </el-tooltip>
              <!-- 一级项目节点：验收进度 100% 才允许归档；未全部验收时按钮禁用并提示 -->
              <el-button
                v-if="row.nodeType === 'project' && !row.raw.archived"
                link
                type="primary"
                :disabled="(row.raw.percent ?? 0) < 100"
                :title="(row.raw.percent ?? 0) < 100 ? '项目尚有明细未完成验收，不可归档' : ''"
                @click.stop="handleArchive(row)"
              >归档</el-button>
              <!-- 三级明细节点：验收按钮；施工中 / 未开工禁用并提示；按三级配色为橙色（warning） -->
              <el-tooltip
                v-if="row.nodeType === 'detail' && row.acceptStatus !== 'ACCEPTED'"
                :content="acceptDisabledTip(row)"
                :disabled="!acceptDisabledTip(row)"
                placement="top"
              >
                <span class="accept-btn-wrap">
                  <el-button
                    link
                    type="warning"
                    :disabled="!!acceptDisabledTip(row)"
                    @click.stop="openAcceptForm(row)"
                  >验收</el-button>
                </span>
              </el-tooltip>
              <!-- 已验收状态的三级节点不再显示验收按钮 -->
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

    <!-- 查看弹窗：三级分别展示不同内容 -->
    <el-dialog
      v-model="viewVisible"
      :title="viewTitle"
      :width="'1000px'"
      :height="'100vh'"
      top="0"
      class="accept-view-dialog"
      destroy-on-close
    >
      <!-- 一级：验收详情 / 立项 / 资金 / 施工 四个页签 -->
      <template v-if="viewRow?.nodeType === 'project'">
        <div v-loading="extraLoading">
          <el-tabs v-model="viewTab">
            <el-tab-pane label="验收详情" name="accept">
        <el-descriptions :column="3" border>
          <el-descriptions-item label="项目编号">{{ viewRow.code || '-' }}</el-descriptions-item>
          <el-descriptions-item label="项目名称">{{ viewRow.name || '-' }}</el-descriptions-item>
          <el-descriptions-item label="项目类别">{{ viewRow.category || '-' }}</el-descriptions-item>
          <el-descriptions-item label="项目类型">{{ viewRow.type || '-' }}</el-descriptions-item>
          <el-descriptions-item label="提交时间">{{ $formatDate(viewRow.raw.submitTime) }}</el-descriptions-item>
          <el-descriptions-item label="验收进度">
            <div class="simple-progress simple-progress--inline">
              <div class="simple-progress__bar">
                <div
                  class="simple-progress__fill"
                  :style="{ width: (viewRow!.percent || 0) + '%' }"
                />
              </div>
              <span class="simple-progress__score">
                {{ (viewRow!).raw?.acceptedCount || 0 }}/{{ (viewRow!).raw?.totalCount || 0 }}
              </span>
            </div>
          </el-descriptions-item>
          <el-descriptions-item label="项目预算">{{ formatMoney(viewRow.budget) }} 元</el-descriptions-item>
          <el-descriptions-item label="归档状态">
            <el-tag v-if="viewRow.raw.archived" type="success" size="small">已归档</el-tag>
            <el-tag v-else type="info" size="small">未归档</el-tag>
          </el-descriptions-item>
        </el-descriptions>

        <el-divider content-position="left">验收记录</el-divider>
        <el-empty
          v-if="!viewRow?.raw.acceptanceRecords?.length"
          description="暂无验收记录"
          :image-size="60"
        />
        <el-table v-else :data="viewRow?.raw.acceptanceRecords || []" size="small" border>
          <el-table-column label="验收结果" width="140">
            <template #default="{ row }">
              {{ dictLabel('yan_shou_jie_guo', row.acceptResult) || '-' }}
            </template>
          </el-table-column>
          <el-table-column prop="acceptTime" label="验收时间" width="170" :formatter="$formatDateCell" />
          <el-table-column prop="acceptBy" label="验收人" width="120" />
          <el-table-column prop="remark" label="验收备注" min-width="200" show-overflow-tooltip />
          <el-table-column label="附件" width="110">
            <template #default="{ row }">
              <el-button
                v-if="row.attachments?.length"
                link
                type="primary"
                @click="openRecordAttachments(row)"
              >附件 ({{ row.attachments.length }})</el-button>
              <span v-else class="declare-no-attachment-text">-</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="80">
            <template #default="{ row }">
              <el-button link type="primary" @click="openRecordEdit(row)">编辑</el-button>
            </template>
          </el-table-column>
        </el-table>

        <el-divider content-position="left">验收情况（事项申报 + 明细）</el-divider>

        <!-- 事项申报 + 明细，可展开树形表格 -->
        <el-table
          :data="viewAcceptRows"
          row-key="vtKey"
          :tree-props="{ children: 'children', hasChildren: 'hasChildren' }"
          default-expand-all
          border
          size="small"
          class="accept-tree-table"
        >
          <el-table-column label="申报编号" width="180">
            <template #default="{ row }">
              <span class="accept-tree-cell">
                <el-icon
                  v-if="row.vtKind === 'declare'"
                  class="accept-tree-kind accept-tree-kind--declare"
                ><svg xmlns="http://www.w3.org/2000/svg" width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="#22619e" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m6 14 1.45-2.9A2 2 0 0 1 9.24 10H20a2 2 0 0 1 1.94 2.5l-1.55 6a2 2 0 0 1-1.94 1.5H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h3.9a2 2 0 0 1 1.69.9l.81 1.2a2 2 0 0 0 1.67.9H18a2 2 0 0 1 2 2v2"/></svg></el-icon>
                <el-icon
                  v-else-if="row.detailType === 'FACILITY'"
                  class="detail-type-icon detail-type-icon--facility"
                ><OfficeBuilding /></el-icon>
                <el-icon
                  v-else
                  class="detail-type-icon detail-type-icon--household"
                ><UserFilled /></el-icon>
                <el-tooltip
                  :content="row.code || '-'"
                  placement="top"
                  :show-after="200"
                >
                  <span class="accept-tree-cell__text">{{ row.code || '-' }}</span>
                </el-tooltip>
              </span>
            </template>
          </el-table-column>
          <el-table-column label="申报标题" min-width="160" show-overflow-tooltip>
            <template #default="{ row }">{{ row.name || '-' }}</template>
          </el-table-column>
          <el-table-column label="申报类型" width="130">
            <template #default="{ row }">
              <template v-if="row.vtKind === 'declare'">{{ dictLabel('shen_bao_lei_xing', row.source) }}</template>
              <template v-else>-</template>
            </template>
          </el-table-column>
          <el-table-column label="申报类别" width="130">
            <template #default="{ row }">
              <template v-if="row.vtKind === 'declare'">{{ dictLabel('shen_bao_lei_bie', row.category) }}</template>
              <template v-else>{{ row.source || '-' }}</template>
            </template>
          </el-table-column>
          <el-table-column label="验收进度" width="180">
            <template #default="{ row }">
              <template v-if="row.vtKind === 'declare'">
                <div class="simple-progress">
                  <div class="simple-progress__bar">
                    <div
                      class="simple-progress__fill"
                      :style="{ width: (row.percent || 0) + '%' }"
                    />
                  </div>
                  <span class="simple-progress__score">
                    {{ row.acceptedCount || 0 }}/{{ row.totalCount || 0 }}
                  </span>
                </div>
              </template>
              <template v-else>
                <el-tag
                  v-if="row.acceptStatus === 'ACCEPTED'"
                  type="success"
                  size="small"
                >已验收</el-tag>
                <el-tag
                  v-else-if="row.acceptStatus === 'REJECTED'"
                  type="danger"
                  size="small"
                >未通过</el-tag>
                <el-tag v-else type="warning" size="small">待验收</el-tag>
              </template>
            </template>
          </el-table-column>
          <el-table-column label="验收资料附件" min-width="200">
            <template #default="{ row }">
              <template v-if="row.vtKind === 'detail'">
                <template v-if="row.acceptanceAttachments?.length">
                  <div v-for="file in row.acceptanceAttachments" :key="file.id" class="record-attachment">
                    <span class="attachment-file-name" :title="file.fileName" @click="openFile(file)">{{ file.fileName }}</span>
                    <el-icon class="upload-file-download" @click="openFile(file, true)"><Download /></el-icon>
                  </div>
                </template>
                <span v-else class="declare-no-attachment-text">-</span>
              </template>
              <template v-else>-</template>
            </template>
          </el-table-column>
        </el-table>
            </el-tab-pane>

            <!-- 立项页签：与立项管理一级查看“项目立项”页签一致 -->
            <el-tab-pane label="立项" name="approval">
              <el-descriptions :column="2" border>
                <el-descriptions-item label="项目编号">{{ viewApproval?.approvalCode || '-' }}</el-descriptions-item>
                <el-descriptions-item label="项目名称">{{ viewApproval?.projectName || '-' }}</el-descriptions-item>
                <el-descriptions-item label="项目类别">
                  {{ dictLabel('xiang_mu_lei_bie', viewApproval?.projectCategory) || '-' }}
                </el-descriptions-item>
                <el-descriptions-item label="项目类型">
                  {{ dictLabel('xiang_mu_lei_xing', viewApproval?.projectType) || '-' }}
                </el-descriptions-item>
                <el-descriptions-item label="项目预算">{{ formatMoney(viewApproval?.budget) }} 元</el-descriptions-item>
                <el-descriptions-item label="负责人">{{ viewApproval?.leader || '-' }}</el-descriptions-item>
                <el-descriptions-item label="提交时间">{{ $formatDate(viewApproval?.submitTime) }}</el-descriptions-item>
                <el-descriptions-item label="备注" :span="2">{{ viewApproval?.remark || '-' }}</el-descriptions-item>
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
                      <span class="attachment-file-name" :title="row.fileName" @click="openFile(row)">{{ row.fileName || '-' }}</span>
                      <el-icon class="attachment-file-download" title="下载" @click.stop="openFile(row, true)">
                        <Download />
                      </el-icon>
                    </div>
                  </template>
                </el-table-column>
                <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
              </el-table>
            </el-tab-pane>

            <!-- 资金页签：与资金管理一级查看“项目资金”页签一致 -->
            <el-tab-pane label="资金" name="fund">
              <el-descriptions :column="3" border>
                <el-descriptions-item label="项目编号">{{ viewFund?.code || '-' }}</el-descriptions-item>
                <el-descriptions-item label="项目名称">{{ viewFund?.name || '-' }}</el-descriptions-item>
                <el-descriptions-item label="项目类别">
                  {{ dictLabel('xiang_mu_lei_bie', viewFund?.category) || '-' }}
                </el-descriptions-item>
                <el-descriptions-item label="项目类型">
                  {{ dictLabel('xiang_mu_lei_xing', viewFund?.type) || '-' }}
                </el-descriptions-item>
                <el-descriptions-item label="项目预算">{{ formatMoney(viewFund?.budget) }} 元</el-descriptions-item>
                <el-descriptions-item label="拨付金额">{{ formatMoney(viewFund?.allocatedAmount) }} 元</el-descriptions-item>
                <el-descriptions-item label="结余">{{ formatMoney(viewFund?.balance) }} 元</el-descriptions-item>
              </el-descriptions>

              <el-divider content-position="left">资金流水</el-divider>
              <el-table :data="viewFund?.records || []" size="small" border>
                <el-table-column label="资金类型" width="110">
                  <template #default="{ row }">{{ dictLabel('zi_jin_lei_xing', row.fundType) || '-' }}</template>
                </el-table-column>
                <el-table-column label="资金来源" width="120">
                  <template #default="{ row }">{{ dictLabel('zi_jin_lai_yuan', row.fundSource) || '-' }}</template>
                </el-table-column>
                <el-table-column label="金额（元）" width="130" align="right">
                  <template #default="{ row }">{{ formatMoney(row.amount) }}</template>
                </el-table-column>
                <el-table-column prop="createBy" label="操作人" width="100" />
                <el-table-column prop="createTime" label="时间" width="165" :formatter="$formatDateCell" />
                <el-table-column prop="remark" label="拨付说明" min-width="150" show-overflow-tooltip />
                <el-table-column label="附件" width="130" align="center">
                  <template #default="{ row }">
                    <el-button
                      v-if="row.attachments?.length"
                      link
                      type="primary"
                      @click="openExtraAttachList(row.attachments, '资金凭证附件', 'zi_jin_fu_jian_lei_xing')"
                    >附件 ({{ row.attachments.length }})</el-button>
                    <span v-else class="declare-no-attachment-text">-</span>
                  </template>
                </el-table-column>
              </el-table>
            </el-tab-pane>

            <!-- 施工页签：与施工管理一级查看一致（施工详情 + 明细进度 + 施工单位信息 + 施工资料附件） -->
            <el-tab-pane label="施工" name="construction">
              <el-descriptions :column="2" border>
                <el-descriptions-item label="项目编码">{{ constructionView?.code || '-' }}</el-descriptions-item>
                <el-descriptions-item label="项目名称">{{ constructionView?.name || '-' }}</el-descriptions-item>
                <el-descriptions-item label="项目类别">
                  {{ dictLabel('xiang_mu_lei_bie', constructionView?.category) || '-' }}
                </el-descriptions-item>
                <el-descriptions-item label="项目来源">
                  {{ dictLabel('xiang_mu_lei_xing', constructionView?.source) || '-' }}
                </el-descriptions-item>
                <el-descriptions-item label="状态" :span="2">
                  <span class="status-tag" :class="`status-tag--${constructionView?.status}`">
                    {{ buildStatusLabel(constructionView?.status) }}
                  </span>
                </el-descriptions-item>
              </el-descriptions>

              <el-divider content-position="left">明细进度</el-divider>
              <el-empty v-if="!constructionDetails.length" description="暂无农户/设施明细" :image-size="60" />
              <el-table v-else :data="constructionDetails" size="small" border>
                <el-table-column label="类型" width="130">
                  <template #default="{ row }">{{ detailTypeLabel(row.detailType) }}</template>
                </el-table-column>
                <el-table-column label="农户/设施名称" min-width="160">
                  <template #default="{ row }">{{ row.name || '-' }}</template>
                </el-table-column>
                <el-table-column label="户号/编码" width="150">
                  <template #default="{ row }">{{ row.code || '-' }}</template>
                </el-table-column>
                <el-table-column label="所属区划" width="130">
                  <template #default="{ row }">{{ row.source || '-' }}</template>
                </el-table-column>
                <el-table-column label="巡检状态" width="100" align="center">
                  <template #default="{ row }">
                    <span
                      v-if="row.detailLogSnapshot?.inspectionStatus"
                      class="status-tag"
                      :class="`status-tag--${row.detailLogSnapshot.inspectionStatus === 'PASS' ? 'COMPLETED' : 'FAIL'}`"
                    >{{ inspectionLabel(row.detailLogSnapshot.inspectionStatus) }}</span>
                    <span v-else>-</span>
                  </template>
                </el-table-column>
                <el-table-column label="施工状态" width="110" align="center">
                  <template #default="{ row }">
                    <span
                      v-if="row.detailLogSnapshot?.constructionStatus"
                      class="status-tag"
                      :class="`status-tag--${row.detailLogSnapshot.inspectionStatus === 'FAIL' ? 'SUSPENDED' : row.detailLogSnapshot.constructionStatus}`"
                    >{{ row.detailLogSnapshot.inspectionStatus === 'FAIL' ? '暂停施工' : buildStatusLabel(row.detailLogSnapshot.constructionStatus) }}</span>
                    <span v-else>-</span>
                  </template>
                </el-table-column>
                <el-table-column label="巡检日期" width="120">
                  <template #default="{ row }">{{ $formatDate(row.detailLogSnapshot?.constructionDate) }}</template>
                </el-table-column>
                <el-table-column label="施工内容" min-width="220" show-overflow-tooltip>
                  <template #default="{ row }">{{ row.detailLogSnapshot?.content || '-' }}</template>
                </el-table-column>
                <el-table-column label="附件" width="100" align="center">
                  <template #default="{ row }">
                    <el-button
                      v-if="row.detailLogSnapshot?.attachments?.length"
                      link
                      type="primary"
                      @click="openConstructionAttachments(row.detailLogSnapshot)"
                    >附件（{{ row.detailLogSnapshot.attachments.length }}）</el-button>
                    <span v-else>-</span>
                  </template>
                </el-table-column>
              </el-table>

              <el-divider content-position="left">施工单位信息</el-divider>
              <el-descriptions :column="2" border>
                <el-descriptions-item label="施工单位名称">{{ constructionView?.builder || '-' }}</el-descriptions-item>
                <el-descriptions-item label="承包人姓名">{{ constructionView?.contractorName || '-' }}</el-descriptions-item>
                <el-descriptions-item label="承包人联系电话">{{ constructionView?.contractorPhone || '-' }}</el-descriptions-item>
                <el-descriptions-item label="负责人姓名">{{ constructionView?.leaderName || '-' }}</el-descriptions-item>
                <el-descriptions-item label="负责人联系电话" :span="2">{{ constructionView?.leaderPhone || '-' }}</el-descriptions-item>
              </el-descriptions>

              <el-divider content-position="left">施工资料附件</el-divider>
              <el-empty v-if="!constructionView?.attachments?.length" description="暂无施工资料" :image-size="60" />
              <el-table v-else :data="constructionView.attachments" size="small" border>
                <el-table-column label="附件类型" width="120" align="center">
                  <template #default="{ row }">
                    {{ dictLabel('fu_jian_lei_xing', row.attachmentType) || row.attachmentType || '-' }}
                  </template>
                </el-table-column>
                <el-table-column label="文件名" min-width="240">
                  <template #default="{ row }">
                    <div class="attachment-file-cell">
                      <span class="attachment-file-name" :title="row.fileName" @click="openFile(row)">{{ row.fileName || '-' }}</span>
                      <el-icon class="attachment-file-download" title="下载" @click.stop="openFile(row, true)">
                        <Download />
                      </el-icon>
                    </div>
                  </template>
                </el-table-column>
                <el-table-column label="备注" min-width="160">
                  <template #default="{ row }">{{ row.remark || '-' }}</template>
                </el-table-column>
              </el-table>
            </el-tab-pane>
          </el-tabs>
        </div>
      </template>

      <!-- 二级：验收详情 / 立项 / 资金 / 施工 四个页签 -->
      <template v-else-if="viewRow?.nodeType === 'declare'">
        <div v-loading="extraLoading">
          <el-tabs v-model="viewTabDeclare">
            <el-tab-pane label="验收详情" name="accept">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="申报编号">{{ viewRow.code || '-' }}</el-descriptions-item>
          <el-descriptions-item label="申报标题">{{ viewRow.name || '-' }}</el-descriptions-item>
          <el-descriptions-item label="申报类型">{{ viewRow.type || '-' }}</el-descriptions-item>
          <el-descriptions-item label="申报类别">{{ viewRow.category || '-' }}</el-descriptions-item>
          <el-descriptions-item label="验收进度">
            <div class="simple-progress simple-progress--inline">
              <div class="simple-progress__bar">
                <div
                  class="simple-progress__fill"
                  :style="{ width: (viewRow!.percent || 0) + '%' }"
                />
              </div>
              <span class="simple-progress__score">
                {{ (viewRow!).acceptedCount || 0 }}/{{ (viewRow!).totalCount || 0 }}
              </span>
            </div>
          </el-descriptions-item>
          <el-descriptions-item label="申报内容" :span="1">{{ viewRow.raw.declareContent || '-' }}</el-descriptions-item>
        </el-descriptions>

        <el-divider content-position="left">验收记录</el-divider>
        <el-empty
          v-if="!viewRow?.raw.acceptanceRecords?.length"
          description="暂无验收记录"
          :image-size="60"
        />
        <el-table v-else :data="viewRow?.raw.acceptanceRecords || []" size="small" border>
          <el-table-column label="验收结果" width="140">
            <template #default="{ row }">
              {{ dictLabel('yan_shou_jie_guo', row.acceptResult) || '-' }}
            </template>
          </el-table-column>
          <el-table-column prop="acceptTime" label="验收时间" width="170" :formatter="$formatDateCell" />
          <el-table-column prop="acceptBy" label="验收人" width="120" />
          <el-table-column prop="remark" label="验收备注" min-width="200" show-overflow-tooltip />
          <el-table-column label="附件" width="110">
            <template #default="{ row }">
              <el-button
                v-if="row.attachments?.length"
                link
                type="primary"
                @click="openRecordAttachments(row)"
              >附件 ({{ row.attachments.length }})</el-button>
              <span v-else class="declare-no-attachment-text">-</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="80">
            <template #default="{ row }">
              <el-button link type="primary" @click="openRecordEdit(row)">编辑</el-button>
            </template>
          </el-table-column>
        </el-table>

        <el-divider content-position="left">申报明细验收情况</el-divider>
        <el-table :data="viewRow.raw.children || []" border size="small">
          <el-table-column label="序号" width="60" type="index" />
          <el-table-column label="农户/设施名称" min-width="130" show-overflow-tooltip>
            <template #default="{ row }">{{ row.name || '-' }}</template>
          </el-table-column>
          <el-table-column label="户号/编码" width="130">
            <template #default="{ row }">{{ row.code || '-' }}</template>
          </el-table-column>
          <el-table-column label="所属区划" width="140">
            <template #default="{ row }">{{ row.source || '-' }}</template>
          </el-table-column>
          <el-table-column label="事项说明" min-width="140" show-overflow-tooltip>
            <template #default="{ row }">{{ row.detailRemark || '-' }}</template>
          </el-table-column>
          <el-table-column label="验收状态" width="100">
            <template #default="{ row }">
              <el-tag
                v-if="row.acceptStatus === 'ACCEPTED'"
                type="success"
                size="small"
              >已验收</el-tag>
              <el-tag
                v-else-if="row.acceptStatus === 'REJECTED'"
                type="danger"
                size="small"
              >未通过</el-tag>
              <el-tag v-else type="warning" size="small">待验收</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="验收资料附件" min-width="160">
            <template #default="{ row }">
              <template v-if="row.acceptanceAttachments?.length">
                <div v-for="file in row.acceptanceAttachments" :key="file.id" class="record-attachment">
                  <span class="attachment-file-name" :title="file.fileName" @click="openFile(file)">{{ file.fileName }}</span>
                  <el-icon class="upload-file-download" @click="openFile(file, true)"><Download /></el-icon>
                </div>
              </template>
              <span v-else class="declare-no-attachment-text">-</span>
            </template>
          </el-table-column>
        </el-table>
            </el-tab-pane>

            <!-- 立项页签：与立项管理二级查看“事项申报”页签一致 -->
            <el-tab-pane label="立项" name="approval">
              <el-descriptions :column="2" border>
                <el-descriptions-item label="申报编号">{{ viewApprovalDeclare?.declareCode || '-' }}</el-descriptions-item>
                <el-descriptions-item label="申报标题">{{ viewApprovalDeclare?.declareName || '-' }}</el-descriptions-item>
                <el-descriptions-item label="申报类别">
                  {{ dictLabel('shen_bao_lei_bie', viewApprovalDeclare?.declareCategory) || '-' }}
                </el-descriptions-item>
                <el-descriptions-item label="申报类型">
                  {{ dictLabel('shen_bao_lei_xing', viewApprovalDeclare?.declareType) || '-' }}
                </el-descriptions-item>
                <el-descriptions-item label="申报金额">{{ formatMoney(viewApprovalDeclare?.budget) }} 元</el-descriptions-item>
                <el-descriptions-item label="申报内容" :span="2">{{ viewApprovalDeclare?.declareContent || '-' }}</el-descriptions-item>
              </el-descriptions>

              <el-divider content-position="left">申报材料附件</el-divider>
              <el-empty
                v-if="!(viewApprovalDeclare?.declarationAttachments?.length ?? viewApprovalDeclare?.attachments?.length)"
                description="暂无申报材料附件"
                :image-size="60"
              />
              <el-table
                v-else
                :data="viewApprovalDeclare?.declarationAttachments?.length ? viewApprovalDeclare.declarationAttachments : (viewApprovalDeclare?.attachments || [])"
                size="small"
                border
              >
                <el-table-column label="附件类型" width="120" align="center">
                  <template #default="{ row }">
                    {{ dictLabel('li_xiang_fu_jian_lei_xing', row.attachmentType) || '-' }}
                  </template>
                </el-table-column>
                <el-table-column label="文件名称" min-width="220">
                  <template #default="{ row }">
                    <div class="attachment-file-cell">
                      <span class="attachment-file-name" :title="row.fileName" @click="openFile(row)">{{ row.fileName || '-' }}</span>
                      <el-icon class="attachment-file-download" title="下载" @click.stop="openFile(row, true)">
                        <Download />
                      </el-icon>
                    </div>
                  </template>
                </el-table-column>
                <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
              </el-table>
            </el-tab-pane>

            <!-- 资金页签：与资金管理二级查看“事项申报资金”页签一致 -->
            <el-tab-pane label="资金" name="fund">
              <el-descriptions :column="2" border>
                <el-descriptions-item label="申报编号">{{ viewFund?.code || '-' }}</el-descriptions-item>
                <el-descriptions-item label="申报标题">{{ viewFund?.name || '-' }}</el-descriptions-item>
                <el-descriptions-item label="申报类别">
                  {{ dictLabel('shen_bao_lei_bie', viewFund?.category) || '-' }}
                </el-descriptions-item>
                <el-descriptions-item label="申报类型">
                  {{ dictLabel('shen_bao_lei_xing', viewFund?.type) || '-' }}
                </el-descriptions-item>
                <el-descriptions-item label="申报金额">{{ formatMoney(viewFund?.budget) }} 元</el-descriptions-item>
                <el-descriptions-item label="申报内容" :span="2">{{ viewFund?.declareContent || '-' }}</el-descriptions-item>
              </el-descriptions>

              <el-divider content-position="left">资金流水</el-divider>
              <el-table :data="viewFund?.records || []" size="small" border>
                <el-table-column label="下拨类型" width="110">
                  <template #default="{ row }">{{ dictLabel('xia_bo_lei_xing', row.fundType) || '-' }}</template>
                </el-table-column>
                <el-table-column label="拨付金额（元）" width="130" align="right">
                  <template #default="{ row }">{{ formatMoney(row.amount) }}</template>
                </el-table-column>
                <el-table-column prop="remark" label="拨付说明" min-width="160" show-overflow-tooltip />
                <el-table-column prop="createBy" label="操作人" width="100" />
                <el-table-column prop="createTime" label="时间" width="165" :formatter="$formatDateCell" />
                <el-table-column label="附件" width="130" align="center">
                  <template #default="{ row }">
                    <el-button
                      v-if="row.attachments?.length"
                      link
                      type="primary"
                      @click="openExtraAttachList(row.attachments, '资金凭证附件', 'zi_jin_fu_jian_lei_xing')"
                    >附件 ({{ row.attachments.length }})</el-button>
                    <span v-else class="declare-no-attachment-text">-</span>
                  </template>
                </el-table-column>
              </el-table>
            </el-tab-pane>

            <!-- 施工页签：与施工管理二级查看一致（申报信息 + 明细进度） -->
            <el-tab-pane label="施工" name="construction">
              <el-descriptions :column="2" border>
                <el-descriptions-item label="申报编号">{{ constructionDeclare?.code || '-' }}</el-descriptions-item>
                <el-descriptions-item label="申报标题">{{ constructionDeclare?.name || '-' }}</el-descriptions-item>
                <el-descriptions-item label="申报类别">
                  {{ dictLabel('shen_bao_lei_bie', constructionDeclare?.category) || '-' }}
                </el-descriptions-item>
                <el-descriptions-item label="申报类型">
                  {{ dictLabel('shen_bao_lei_xing', constructionDeclare?.source) || '-' }}
                </el-descriptions-item>
                <el-descriptions-item label="施工状态">
                  <span class="status-tag" :class="`status-tag--${constructionDeclare?.status}`">
                    {{ buildStatusLabel(constructionDeclare?.status) }}
                  </span>
                  <span class="status-fraction">{{ constructionDeclare?.numerator }}/{{ constructionDeclare?.totalCount }}</span>
                </el-descriptions-item>
              </el-descriptions>

              <el-divider content-position="left">明细进度</el-divider>
              <el-empty
                v-if="!constructionDeclare?.children?.length"
                description="暂无农户/设施明细"
                :image-size="60"
              />
              <el-table v-else :data="constructionDeclare.children" size="small" border>
                <el-table-column label="类型" width="130">
                  <template #default="{ row }">{{ detailTypeLabel(row.detailType) }}</template>
                </el-table-column>
                <el-table-column label="农户/设施名称" min-width="160">
                  <template #default="{ row }">{{ row.name || '-' }}</template>
                </el-table-column>
                <el-table-column label="户号/编码" width="150">
                  <template #default="{ row }">{{ row.code || '-' }}</template>
                </el-table-column>
                <el-table-column label="所属区划" width="130">
                  <template #default="{ row }">{{ row.source || '-' }}</template>
                </el-table-column>
                <el-table-column label="巡检状态" width="100" align="center">
                  <template #default="{ row }">
                    <span
                      v-if="row.detailLogSnapshot?.inspectionStatus"
                      class="status-tag"
                      :class="`status-tag--${row.detailLogSnapshot.inspectionStatus === 'PASS' ? 'COMPLETED' : 'FAIL'}`"
                    >{{ inspectionLabel(row.detailLogSnapshot.inspectionStatus) }}</span>
                    <span v-else>-</span>
                  </template>
                </el-table-column>
                <el-table-column label="施工状态" width="110" align="center">
                  <template #default="{ row }">
                    <span
                      v-if="row.detailLogSnapshot?.constructionStatus"
                      class="status-tag"
                      :class="`status-tag--${row.detailLogSnapshot.inspectionStatus === 'FAIL' ? 'SUSPENDED' : row.detailLogSnapshot.constructionStatus}`"
                    >{{ row.detailLogSnapshot.inspectionStatus === 'FAIL' ? '暂停施工' : buildStatusLabel(row.detailLogSnapshot.constructionStatus) }}</span>
                    <span v-else>-</span>
                  </template>
                </el-table-column>
                <el-table-column label="巡检日期" width="120">
                  <template #default="{ row }">{{ $formatDate(row.detailLogSnapshot?.constructionDate) }}</template>
                </el-table-column>
                <el-table-column label="施工内容" min-width="220" show-overflow-tooltip>
                  <template #default="{ row }">{{ row.detailLogSnapshot?.content || '-' }}</template>
                </el-table-column>
                <el-table-column label="附件" width="100" align="center">
                  <template #default="{ row }">
                    <el-button
                      v-if="row.detailLogSnapshot?.attachments?.length"
                      link
                      type="primary"
                      @click="openConstructionAttachments(row.detailLogSnapshot)"
                    >附件（{{ row.detailLogSnapshot.attachments.length }}）</el-button>
                    <span v-else>-</span>
                  </template>
                </el-table-column>
              </el-table>
            </el-tab-pane>
          </el-tabs>
        </div>
      </template>

      <!-- 三级：验收详情 / 立项 / 资金 / 施工 四个页签 -->
      <template v-else>
        <div v-loading="extraLoading">
          <el-tabs v-model="viewTabDetail">
            <el-tab-pane label="验收详情" name="accept">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="农户/设施名称">
            <el-icon
              v-if="viewRow?.detailType === 'FACILITY'"
              class="detail-type-icon detail-type-icon--facility"
            ><OfficeBuilding /></el-icon>
            <el-icon v-else class="detail-type-icon detail-type-icon--household"><UserFilled /></el-icon>
            <span style="margin-left: 4px">{{ viewRow?.name || '-' }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="户号/编码">{{ viewRow?.code || '-' }}</el-descriptions-item>
          <el-descriptions-item label="所属区划">{{ viewRow?.source || '-' }}</el-descriptions-item>
          <el-descriptions-item label="事项说明">{{ viewRow?.raw.detailRemark || '-' }}</el-descriptions-item>
          <el-descriptions-item label="验收状态">
            <el-tag
              v-if="viewRow?.acceptStatus === 'ACCEPTED'"
              type="success"
              size="small"
            >已验收</el-tag>
            <el-tag
              v-else-if="viewRow?.acceptStatus === 'REJECTED'"
              type="danger"
              size="small"
            >未通过</el-tag>
            <el-tag v-else type="warning" size="small">待验收</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="验收结果">
            {{ dictLabel('yan_shou_jie_guo', viewRow?.raw.acceptResult) || '-' }}
          </el-descriptions-item>
          <el-descriptions-item label="验收时间">{{ $formatDate(viewRow?.raw.acceptTime) }}</el-descriptions-item>
          <el-descriptions-item label="验收人">{{ viewRow?.raw.acceptBy || '-' }}</el-descriptions-item>
          <el-descriptions-item label="验收备注" :span="2">{{ viewRow?.raw.acceptRemark || '-' }}</el-descriptions-item>
        </el-descriptions>

        <el-divider content-position="left">验收记录</el-divider>
        <el-empty
          v-if="!viewRow?.raw.acceptanceRecords?.length"
          description="暂无验收记录"
          :image-size="60"
        />
        <el-table v-else :data="viewRow?.raw.acceptanceRecords || []" size="small" border>
          <el-table-column label="验收结果" width="140">
            <template #default="{ row }">
              {{ dictLabel('yan_shou_jie_guo', row.acceptResult) || '-' }}
            </template>
          </el-table-column>
          <el-table-column prop="acceptTime" label="验收时间" width="170" :formatter="$formatDateCell" />
          <el-table-column prop="acceptBy" label="验收人" width="120" />
          <el-table-column prop="remark" label="验收备注" min-width="200" show-overflow-tooltip />
          <el-table-column label="附件" width="110">
            <template #default="{ row }">
              <el-button
                v-if="row.attachments?.length"
                link
                type="primary"
                @click="openRecordAttachments(row)"
              >附件 ({{ row.attachments.length }})</el-button>
              <span v-else class="declare-no-attachment-text">-</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="80">
            <template #default="{ row }">
              <el-button link type="primary" @click="openRecordEdit(row)">编辑</el-button>
            </template>
          </el-table-column>
        </el-table>
            </el-tab-pane>

            <!-- 立项页签：与立项管理三级查看一致 -->
            <el-tab-pane label="立项" name="approval">
              <el-descriptions :column="2" border>
                <el-descriptions-item label="明细类型">{{ detailTypeLabel(viewApprovalDetail?.detailType) }}</el-descriptions-item>
                <el-descriptions-item label="农户/设施名称">{{ viewApprovalDetail?.targetName || '-' }}</el-descriptions-item>
                <el-descriptions-item label="户号/编码">{{ viewApprovalDetail?.targetCode || '-' }}</el-descriptions-item>
                <el-descriptions-item label="所属区划">{{ viewApprovalDetail?.regionName || '-' }}</el-descriptions-item>
                <el-descriptions-item label="申报金额">{{ formatMoney(viewApprovalDetail?.amount) }} 元</el-descriptions-item>
                <el-descriptions-item label="事项说明">{{ viewApprovalDetail?.remark || '-' }}</el-descriptions-item>
              </el-descriptions>
              <!-- 申报材料附件：明细自身的附件，与立项管理三级查看一致 -->
              <el-divider content-position="left">申报材料附件</el-divider>
              <el-empty
                v-if="!viewApprovalDetail?.attachments?.length"
                description="暂无申报材料附件"
                :image-size="60"
              />
              <el-table v-else :data="viewApprovalDetail.attachments" size="small" border>
                <el-table-column label="附件类型" width="120" align="center">
                  <template #default="{ row }">
                    {{ dictLabel('fu_jian_lei_xing', row.attachmentType) || '-' }}
                  </template>
                </el-table-column>
                <el-table-column label="文件名称" min-width="220">
                  <template #default="{ row }">
                    <div class="attachment-file-cell">
                      <span class="attachment-file-name" :title="row.fileName" @click="openFile(row)">{{ row.fileName }}</span>
                      <el-icon class="attachment-file-download" title="下载" @click.stop="openFile(row, true)">
                        <Download />
                      </el-icon>
                    </div>
                  </template>
                </el-table-column>
                <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
              </el-table>
            </el-tab-pane>

            <!-- 资金页签：与资金管理三级查看“明细资金”页签一致 -->
            <el-tab-pane label="资金" name="fund">
              <el-descriptions :column="2" border>
                <el-descriptions-item label="农户/设施名称">{{ viewFund?.name || '-' }}</el-descriptions-item>
                <el-descriptions-item label="户号/编码">{{ viewFund?.code || '-' }}</el-descriptions-item>
                <el-descriptions-item label="所属区划">{{ viewFund?.type || '-' }}</el-descriptions-item>
                <el-descriptions-item label="事项说明">{{ viewFund?.detailRemark || '-' }}</el-descriptions-item>
                <el-descriptions-item label="申报金额">{{ formatMoney(viewFund?.budget) }} 元</el-descriptions-item>
                <el-descriptions-item label="拨付金额">{{ formatMoney(viewFund?.allocatedAmount) }} 元</el-descriptions-item>
                <el-descriptions-item label="附件" :span="2">
                  <el-button
                    v-if="viewFund?.materialAttachments?.length"
                    link
                    type="primary"
                    @click="openExtraAttachList(viewFund.materialAttachments || [], '申报材料附件', 'fu_jian_lei_xing')"
                  >附件 ({{ viewFund.materialAttachments.length }})</el-button>
                  <span v-else class="declare-no-attachment-text">-</span>
                </el-descriptions-item>
              </el-descriptions>

              <el-divider content-position="left">资金流水</el-divider>
              <el-table :data="viewFund?.records || []" size="small" border>
                <el-table-column label="下拨类型" width="110">
                  <template #default="{ row }">{{ dictLabel('xia_bo_lei_xing', row.fundType) || '-' }}</template>
                </el-table-column>
                <el-table-column label="拨付金额（元）" width="130" align="right">
                  <template #default="{ row }">{{ formatMoney(row.amount) }}</template>
                </el-table-column>
                <el-table-column prop="remark" label="拨付说明" min-width="160" show-overflow-tooltip />
                <el-table-column prop="createBy" label="操作人" width="100" />
                <el-table-column prop="createTime" label="时间" width="165" :formatter="$formatDateCell" />
                <el-table-column label="附件" width="130" align="center">
                  <template #default="{ row }">
                    <el-button
                      v-if="row.attachments?.length"
                      link
                      type="primary"
                      @click="openExtraAttachList(row.attachments, '资金凭证附件', 'zi_jin_fu_jian_lei_xing')"
                    >附件 ({{ row.attachments.length }})</el-button>
                    <span v-else class="declare-no-attachment-text">-</span>
                  </template>
                </el-table-column>
              </el-table>
            </el-tab-pane>

            <!-- 施工页签：与施工管理三级查看一致（施工记录 + 附件） -->
            <el-tab-pane label="施工" name="construction">
              <el-descriptions :column="2" border>
                <el-descriptions-item label="记录日期">{{ $formatDate(constructionLog?.constructionDate) }}</el-descriptions-item>
                <el-descriptions-item label="巡检人">{{ constructionLog?.inspector || '-' }}</el-descriptions-item>
                <el-descriptions-item label="巡检状态">
                  <span
                    v-if="constructionLog?.inspectionStatus"
                    class="status-tag"
                    :class="`status-tag--${constructionLog.inspectionStatus === 'PASS' ? 'COMPLETED' : 'FAIL'}`"
                  >{{ inspectionLabel(constructionLog.inspectionStatus) }}</span>
                  <span v-else>-</span>
                </el-descriptions-item>
                <el-descriptions-item label="施工状态">
                  <span
                    class="status-tag"
                    :class="constructionLog?.inspectionStatus === 'FAIL' ? 'status-tag--SUSPENDED' : `status-tag--${constructionLog?.constructionStatus}`"
                  >{{ constructionLog?.inspectionStatus === 'FAIL' ? '暂停施工' : buildStatusLabel(constructionLog?.constructionStatus) }}</span>
                </el-descriptions-item>
                <el-descriptions-item label="施工内容描述" :span="2">
                  {{ constructionLog?.content || '-' }}
                </el-descriptions-item>
              </el-descriptions>

              <el-divider content-position="left">巡检明细</el-divider>
              <el-empty v-if="!inspectionHistory.length" description="暂无巡检记录" :image-size="60" />
              <el-table v-else :data="inspectionHistory" size="small" border>
                <el-table-column label="记录日期" width="120">
                  <template #default="{ row }">{{ $formatDate(row.constructionDate) }}</template>
                </el-table-column>
                <el-table-column label="巡检人" width="110">
                  <template #default="{ row }">{{ row.inspector || '-' }}</template>
                </el-table-column>
                <el-table-column label="巡检状态" width="100" align="center">
                  <template #default="{ row }">
                    <span
                      v-if="row.inspectionStatus"
                      class="status-tag"
                      :class="`status-tag--${row.inspectionStatus === 'PASS' ? 'COMPLETED' : 'FAIL'}`"
                    >{{ inspectionLabel(row.inspectionStatus) }}</span>
                    <span v-else>-</span>
                  </template>
                </el-table-column>
                <el-table-column label="施工状态" width="110" align="center">
                  <template #default="{ row }">
                    <span
                      class="status-tag"
                      :class="row.inspectionStatus === 'FAIL' ? 'status-tag--SUSPENDED' : `status-tag--${row.constructionStatus}`"
                    >{{ row.inspectionStatus === 'FAIL' ? '暂停施工' : buildStatusLabel(row.constructionStatus) }}</span>
                  </template>
                </el-table-column>
                <el-table-column label="施工内容" min-width="220" show-overflow-tooltip>
                  <template #default="{ row }">{{ row.content || '-' }}</template>
                </el-table-column>
                <!-- 巡检明细附件：与施工管理三级查看一致，按钮打开附件列表 -->
                <el-table-column label="附件" width="110" align="center">
                  <template #default="{ row }">
                    <el-button
                      v-if="row.attachments?.length"
                      link
                      type="primary"
                      @click="openExtraAttachList(row.attachments, '施工记录附件', 'shi_gong_fu_jian_lei_xing')"
                    >附件 ({{ row.attachments.length }})</el-button>
                    <span v-else class="declare-no-attachment-text">-</span>
                  </template>
                </el-table-column>
              </el-table>
            </el-tab-pane>
          </el-tabs>
        </div>
      </template>
      <template #footer>
        <el-button @click="viewVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 验收记录附件列表弹窗 -->
    <el-dialog
      v-model="recordAttachVisible"
      :title="recordAttachTitle"
      width="760px"
      destroy-on-close
    >
      <el-table :data="recordAttachList" size="small" border>
        <el-table-column label="附件类型" width="120" align="center">
          <template #default="{ row }">
            {{ dictLabel('yan_shou_fu_jian_lei_xing', row.attachmentType) || '-' }}
          </template>
        </el-table-column>
        <el-table-column label="文件名称" min-width="220">
          <template #default="{ row }">
            <div class="attachment-file-cell">
              <span class="attachment-file-name" :title="row.fileName" @click="openFile(row)">{{ row.fileName }}</span>
              <el-icon class="attachment-file-download" title="下载" @click.stop="openFile(row, true)">
                <Download />
              </el-icon>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
      </el-table>
      <template #footer>
        <el-button @click="recordAttachVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 立项申报材料 / 资金凭证 附件列表弹窗 -->
    <el-dialog v-model="extraAttachVisible" :title="extraAttachTitle" width="760px" destroy-on-close>
      <el-table :data="extraAttachList" size="small" border>
        <el-table-column label="附件类型" width="120" align="center">
          <template #default="{ row }">
            {{ dictLabel(extraAttachDictType, row.attachmentType) || '-' }}
          </template>
        </el-table-column>
        <el-table-column label="文件名称" min-width="220">
          <template #default="{ row }">
            <div class="attachment-file-cell">
              <span class="attachment-file-name" :title="row.fileName" @click="openFile(row)">{{ row.fileName || '-' }}</span>
              <el-icon class="attachment-file-download" title="下载" @click.stop="openFile(row, true)">
                <Download />
              </el-icon>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
      </el-table>
      <template #footer>
        <el-button @click="extraAttachVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 施工页签：明细进度附件列表弹窗（与施工管理保持一致） -->
    <el-dialog v-model="constructionAttachVisible" title="附件" width="1000px" destroy-on-close append-to-body>
      <el-table :data="constructionAttachRow?.attachments || []" size="small" border>
        <el-table-column label="附件类型" width="120" align="center">
          <template #default="{ row }">
            {{ dictLabel('shi_gong_fu_jian_lei_xing', row.attachmentType) || '-' }}
          </template>
        </el-table-column>
        <el-table-column label="文件名" min-width="260">
          <template #default="{ row }">
            <template v-if="row.fileKey">
              <el-link type="primary" :underline="false" @click="openFile(row)">{{ row.fileName || '查看附件' }}</el-link>
              <el-icon class="attachment-file-download" title="下载" @click.stop="openFile(row, true)">
                <Download />
              </el-icon>
            </template>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column label="备注" min-width="180">
          <template #default="{ row }">{{ row.remark || '-' }}</template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="constructionAttachVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 编辑验收记录弹窗 -->
    <el-dialog v-model="recordEditVisible" title="编辑验收记录" width="760px" destroy-on-close class="acceptance-record-edit-dialog">
      <el-form ref="recordEditRef" :model="recordEditForm" :rules="recordEditRules" label-width="90px">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="验收结果" prop="acceptResult">
              <el-select v-model="recordEditForm.acceptResult" placeholder="请选择验收结果" style="width: 100%">
                <el-option
                  v-for="item in dictOptions('yan_shou_jie_guo')"
                  :key="item.dictValue"
                  :label="item.dictLabel"
                  :value="item.dictValue"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="验收时间" prop="acceptTime">
              <el-date-picker
                v-model="recordEditForm.acceptTime"
                type="date"
                format="YYYY-MM-DD"
                value-format="YYYY-MM-DD HH:mm:ss"
                placeholder="请选择验收日期"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="验收人" prop="acceptBy">
          <el-input v-model="recordEditForm.acceptBy" placeholder="请输入验收人" maxlength="50" />
        </el-form-item>
        <el-form-item label="验收备注">
          <el-input
            v-model="recordEditForm.remark"
            type="textarea"
            placeholder="请输入验收备注（可选）"
            maxlength="500"
            show-word-limit
            rows="2"
          />
        </el-form-item>

        <!-- 验收资料附件：卡片式多条维护，右侧删除，保存后整体替换 -->
        <div class="attachment-section-header">
          <span class="attachment-section-title">验收资料附件</span>
          <el-button link type="primary" icon="Plus" @click="addRecordEditAttachment">添加附件</el-button>
        </div>
        <div v-if="!recordEditAttachments.length" class="attachment-empty">
          暂无附件，点击上方“添加附件”上传验收资料
        </div>
        <div v-for="(item, index) in recordEditAttachments" :key="index" class="attachment-card">
          <div class="attachment-card-header">
            <span class="attachment-index">{{ index + 1 }}</span>
            <span class="attachment-card-title">附件 #{{ index + 1 }}</span>
            <el-button link type="danger" icon="Delete" @click="removeRecordEditAttachment(index)">删除</el-button>
          </div>
          <div class="attachment-card-body">
            <div class="attachment-field">
              <span class="attachment-field-label">附件类型</span>
              <el-select v-model="item.attachmentType" placeholder="请选择附件类型" clearable style="width: 100%">
                <el-option
                  v-for="opt in dictOptions('yan_shou_fu_jian_lei_xing')"
                  :key="opt.dictValue"
                  :label="opt.dictLabel"
                  :value="opt.dictValue"
                />
              </el-select>
            </div>
            <div class="attachment-field">
              <span class="attachment-field-label">上传附件</span>
              <el-upload :show-file-list="false" multiple :before-upload="uploadRecordEditBefore(index)">
                <div class="upload-trigger">
                  <el-icon><Upload /></el-icon>
                  <span>{{ item.uploading ? '上传中...' : '点击选择文件...' }}</span>
                </div>
              </el-upload>
              <!-- 同一附件类型下可挂多个文件，可单独下载/删除 -->
              <div
                v-for="(f, fi) in item.files"
                :key="f.fileKey + fi"
                class="upload-file-item"
              >
                <el-icon class="upload-file-icon"><Document /></el-icon>
                <span class="upload-file-name" :title="f.fileName">{{ f.fileName }}</span>
                <el-icon class="upload-file-download" title="下载" @click="openFile(f, true)">
                  <Download />
                </el-icon>
                <el-icon class="upload-file-download" title="删除" @click="removeRecordEditAttachmentFile(index, fi)">
                  <Delete />
                </el-icon>
              </div>
            </div>
            <div class="attachment-field">
              <span class="attachment-field-label">备注</span>
              <el-input v-model="item.remark" placeholder="请输入备注（可选）" maxlength="200" />
            </div>
          </div>
        </div>
      </el-form>
      <template #footer>
        <el-button @click="recordEditVisible = false">取消</el-button>
        <el-button type="primary" :loading="recordEditLoading" @click="handleRecordEditSubmit">保存</el-button>
      </template>
    </el-dialog>

    <!-- 验收弹窗：一级项目 / 二级申报 / 三级明细，布局一致 -->
    <el-dialog
      v-model="acceptVisible"
      :title="acceptTitle"
      width="760px"
      destroy-on-close
      class="acceptance-form-dialog"
    >
      <el-form ref="acceptFormRef" :model="acceptForm" :rules="acceptRules" label-width="90px">
        <!-- 一级：项目基础信息 -->
        <el-descriptions
          v-if="acceptRow?.nodeType === 'project'"
          :column="2"
          border
          class="accept-target"
        >
          <el-descriptions-item label="项目编号">{{ acceptRow?.code || '-' }}</el-descriptions-item>
          <el-descriptions-item label="项目名称">{{ acceptRow?.name || '-' }}</el-descriptions-item>
          <el-descriptions-item label="项目类别">{{ acceptRow?.category || '-' }}</el-descriptions-item>
          <el-descriptions-item label="项目类型">{{ acceptRow?.type || '-' }}</el-descriptions-item>
        </el-descriptions>
        <!-- 二级：申报基础信息 -->
        <el-descriptions
          v-else-if="acceptRow?.nodeType === 'declare'"
          :column="2"
          border
          class="accept-target"
        >
          <el-descriptions-item label="申报编号">{{ acceptRow?.code || '-' }}</el-descriptions-item>
          <el-descriptions-item label="申报标题">{{ acceptRow?.name || '-' }}</el-descriptions-item>
          <el-descriptions-item label="申报类型">{{ acceptRow?.type || '-' }}</el-descriptions-item>
          <el-descriptions-item label="申报类别">{{ acceptRow?.category || '-' }}</el-descriptions-item>
        </el-descriptions>
        <!-- 三级：明细基础信息 -->
        <el-descriptions v-else :column="2" border class="accept-target">
          <el-descriptions-item label="验收对象">
            <template v-if="acceptRow">
              <el-icon
                v-if="acceptRow.detailType === 'FACILITY'"
                class="detail-type-icon detail-type-icon--facility"
              ><OfficeBuilding /></el-icon>
              <el-icon v-else class="detail-type-icon detail-type-icon--household"><UserFilled /></el-icon>
              <span style="margin-left: 4px">{{ acceptRow.name }}</span>
            </template>
          </el-descriptions-item>
          <el-descriptions-item label="户号/编码">{{ acceptRow?.code }}</el-descriptions-item>
          <el-descriptions-item label="所属区划" :span="2">{{ acceptRow?.source }}</el-descriptions-item>
          <el-descriptions-item label="事项说明" :span="2">{{ acceptRow?.raw.detailRemark || '-' }}</el-descriptions-item>
        </el-descriptions>

        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="验收结果" prop="acceptResult">
              <el-select v-model="acceptForm.acceptResult" placeholder="请选择验收结果" style="width: 100%">
                <el-option
                  v-for="item in dictOptions('yan_shou_jie_guo')"
                  :key="item.dictValue"
                  :label="item.dictLabel"
                  :value="item.dictValue"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="验收时间" prop="acceptTime">
              <el-date-picker
                v-model="acceptForm.acceptTime"
                type="date"
                format="YYYY-MM-DD"
                value-format="YYYY-MM-DD HH:mm:ss"
                placeholder="请选择验收日期"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="验收人" prop="acceptBy">
          <el-input v-model="acceptForm.acceptBy" placeholder="请输入验收人" maxlength="50" />
        </el-form-item>
        <el-form-item label="验收备注">
          <el-input
            v-model="acceptForm.remark"
            type="textarea"
            placeholder="请输入验收备注（可选）"
            maxlength="500"
            show-word-limit
            rows="2"
          />
        </el-form-item>

        <!-- 验收资料附件：卡片式多条维护，右侧删除 -->
        <div class="attachment-section-header">
          <span class="attachment-section-title">验收资料附件</span>
          <el-button link type="primary" icon="Plus" @click="addAcceptAttachment">添加附件</el-button>
        </div>
        <div v-if="!acceptAttachments.length" class="attachment-empty">
          暂无附件，点击上方“添加附件”上传验收资料
        </div>
        <div v-for="(item, index) in acceptAttachments" :key="index" class="attachment-card">
          <div class="attachment-card-header">
            <span class="attachment-index">{{ index + 1 }}</span>
            <span class="attachment-card-title">附件 #{{ index + 1 }}</span>
            <el-button link type="danger" icon="Delete" @click="removeAcceptAttachment(index)">删除</el-button>
          </div>
          <div class="attachment-card-body">
            <div class="attachment-field">
              <span class="attachment-field-label">附件类型</span>
              <el-select v-model="item.attachmentType" placeholder="请选择附件类型" clearable style="width: 100%">
                <el-option
                  v-for="opt in dictOptions('yan_shou_fu_jian_lei_xing')"
                  :key="opt.dictValue"
                  :label="opt.dictLabel"
                  :value="opt.dictValue"
                />
              </el-select>
            </div>
            <div class="attachment-field">
              <span class="attachment-field-label">上传附件</span>
              <el-upload
                :show-file-list="false"
                multiple
                :before-upload="uploadAcceptBefore(index)"
              >
                <div class="upload-trigger">
                  <el-icon><Upload /></el-icon>
                  <span>{{ item.uploading ? '上传中...' : '点击选择文件...' }}</span>
                </div>
              </el-upload>
              <!-- 同一附件类型下可挂多个文件，可单独下载/删除 -->
              <div
                v-for="(f, fi) in item.files"
                :key="f.fileKey + fi"
                class="upload-file-item"
              >
                <el-icon class="upload-file-icon"><Document /></el-icon>
                <span class="upload-file-name" :title="f.fileName">{{ f.fileName }}</span>
                <el-icon class="upload-file-download" title="下载" @click="openFile(f, true)">
                  <Download />
                </el-icon>
                <el-icon class="upload-file-download" title="删除" @click="removeAcceptAttachmentFile(index, fi)">
                  <Delete />
                </el-icon>
              </div>
            </div>
            <div class="attachment-field">
              <span class="attachment-field-label">备注</span>
              <el-input v-model="item.remark" maxlength="256" placeholder="请输入备注" />
            </div>
          </div>
        </div>
      </el-form>

      <template #footer>
        <el-button @click="acceptVisible = false">取消</el-button>
        <el-button type="primary" :loading="acceptLoading" @click="handleAcceptSubmit">确认验收</el-button>
      </template>
    </el-dialog>

    <!-- 归档表单弹窗：档案编号、存储位置、归档时间、归档人 -->
    <el-dialog
      v-model="archiveVisible"
      :title="`归档确认 - ${archiveRow?.name || ''}`"
      width="560px"
      destroy-on-close
    >
      <el-form
        ref="archiveFormRef"
        :model="archiveForm"
        :rules="archiveFormRules"
        label-width="96px"
        v-loading="archiveSubmitting"
      >
        <el-form-item label="档案编号" prop="archiveNo">
          <el-input
            v-model="archiveForm.archiveNo"
            placeholder="留空则系统自动生成"
            maxlength="64"
          />
        </el-form-item>
        <el-form-item label="存储位置" prop="storageLocation">
          <el-input
            v-model="archiveForm.storageLocation"
            placeholder="请输入存储位置（档案室/档案柜等）"
            maxlength="255"
          />
        </el-form-item>
        <el-form-item label="归档时间" prop="archiveTime">
          <el-date-picker
            v-model="archiveForm.archiveTime"
            type="date"
            placeholder="请选择归档日期"
            format="YYYY-MM-DD"
            value-format="YYYY-MM-DD HH:mm:ss"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="归档人" prop="archiveBy">
          <el-input
            v-model="archiveForm.archiveBy"
            placeholder="请输入归档人"
            maxlength="64"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="archiveVisible = false">取消</el-button>
        <el-button type="primary" :loading="archiveSubmitting" @click="submitArchive">确认归档</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import { useUserStore } from '@/stores/user'
import { getDictByType } from '@/api/dict'
import { uploadFile, getPresignUrl, type FileUploadVO } from '@/api/file'
import type { DictVO } from '@/types/system'
import {
  getAcceptancePage,
  acceptDetail,
  acceptNode,
  updateRecord,
  archive,
  type AcceptanceNodeVO,
  type AcceptanceNodeType,
  type AcceptanceAttachmentVO,
  type AcceptanceRecordVO
} from '@/api/acceptance'
import {
  getApprovalDetail,
  getApprovalAttachments,
  type ApprovalVO,
  type ApprovalDeclareNode,
  type ApprovalDetailNode,
  type ApprovalAttachmentVO
} from '@/api/approval'
import type { FundNodeVO } from '@/api/fund'
import { formatDate } from '@/utils/date'
import {
  getConstructionDetail,
  getDetailLog,
  getDetailLogHistory,
  getConstructionProjectFund,
  getConstructionDeclareFund,
  getConstructionFundDetail,
  type ConstructionNodeVO,
  type ConstructionLogVO
} from '@/api/construction'

/**
 * 验收管理
 * 所属菜单：项目全周期管控 → 验收管理
 * 数据来源：立项管理中审核通过且含申报明细的项目；三级树形：项目 → 申报内容 → 农户/公共基础设施明细
 * 验收进度 = 已验收明细数 / 全部明细数 × 100%
 */
const userStore = useUserStore()

const canAccept = computed(() => userStore.hasPerm('project:acceptance:accept'))
const canArchive = computed(() => userStore.hasPerm('project:acceptance:archive'))

/* ============ 字典 ============ */
const dictMap = ref<Record<string, DictVO[]>>({})
const DICT_TYPES = [
  'xiang_mu_lei_bie',
  'xiang_mu_lei_xing',
  'shen_bao_lei_bie',
  'shen_bao_lei_xing',
  'li_xiang_fu_jian_lei_xing',
  'yan_shou_fu_jian_lei_xing',
  'yan_shou_jie_guo',
  'fu_jian_lei_xing',
  'zi_jin_lei_xing',
  'zi_jin_lai_yuan',
  'zi_jin_fu_jian_lei_xing',
  'xia_bo_lei_xing',
  'shi_gong_fu_jian_lei_xing'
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
  return value || ''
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
interface DisplayRow {
  rowKey: string
  nodeType: AcceptanceNodeType
  detailType?: string
  /** 节点ID */
  nodeId: string
  approvalId: string
  declareId?: string
  detailId?: string
  code: string
  name: string
  category: string
  type: string
  source?: string
  percent: number
  acceptedCount?: number
  totalCount?: number
  acceptStatus?: string
  /** 施工状态：NOT_STARTED未开工 IN_PROGRESS施工中 COMPLETED已完工 */
  buildStatus?: string
  /** 施工进度分子 */
  buildNumerator?: number
  /** 施工进度百分比（0-100） */
  buildPercent?: number
  acceptTime?: string
  acceptBy?: string
  budget?: number
  raw: AcceptanceNodeVO
  children?: DisplayRow[]
  /** 是否含子节点，用于渲染展开箭头 */
  hasChildren?: boolean
}

const queryForm = reactive({
  projectName: '',
  projectCategory: '',
  /** 项目类型：后端字段为 projectSource，字典为 xiang_mu_lei_xing */
  projectSource: ''
})
const loading = ref(false)
const tableData = ref<DisplayRow[]>([])
const pageNum = ref(1)
const pageSize = ref(10)
const total = ref(0)

/** 已展开的节点集合（默认全部收起），刷新数据后保留展开状态，避免操作后层级自动收起 */
const expandedKeys = ref<Set<string>>(new Set())

/** 收集所有含子节点的行标识，用于校验刷新后仍存在的节点 */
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

/** 手写展开/收起，保证三个层级的缩进与资金管理、立项管理完全一致 */
const toggleRow = (key: string) => {
  const next = new Set(expandedKeys.value)
  if (next.has(key)) {
    next.delete(key)
  } else {
    next.add(key)
  }
  expandedKeys.value = next
}

const visibleRows = computed(() => {
  const rows: DisplayRow[] = []
  const walk = (list: DisplayRow[]) => {
    list.forEach((row) => {
      rows.push({ ...row, children: undefined })
      if (row.children?.length && expandedKeys.value.has(row.rowKey)) {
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
  if (row.nodeType === 'project') classes.push('acceptance-row-l1')
  else if (row.nodeType === 'declare') classes.push('acceptance-row-l2')
  else if (row.nodeType === 'detail') classes.push('accept-detail-row')
  if (row.hasChildren) classes.push('acceptance-row-expandable')
  return classes.join(' ')
}

/** 整行点击展开/收起：仅有子节点的行响应，操作列按钮已用 @click.stop 阻止冒泡 */
const handleRowClick = (row: DisplayRow) => {
  if (row.hasChildren) {
    toggleRow(row.rowKey)
  }
}

const toDisplay = (node: AcceptanceNodeVO, approvalId: string, declareId?: string): DisplayRow => {
  const rawNode = node as AcceptanceNodeVO
  const displayRow: DisplayRow = {
    rowKey: `${node.nodeType[0]}_${node.id}`,
    nodeType: node.nodeType,
    detailType: node.detailType,
    nodeId: node.id,
    approvalId,
    declareId: node.nodeType === 'declare' ? node.id : declareId,
    detailId: node.nodeType === 'detail' ? node.id : undefined,
    code: node.code || '',
    name: node.name || '',
    category: getCategoryLabel(node),
    type: getTypeLabel(node),
    source: node.source,
    percent: node.percent || 0,
    acceptedCount: node.acceptedCount,
    totalCount: node.totalCount,
    acceptStatus: node.acceptStatus,
    buildStatus: node.buildStatus,
    buildNumerator: node.buildNumerator,
    buildPercent: node.buildPercent,
    acceptTime: node.acceptTime,
    acceptBy: node.acceptBy,
    budget: node.budget,
    raw: rawNode,
    hasChildren: (node.children || []).length > 0,
    children: (node.children || []).map((child) =>
      toDisplay(child, approvalId, node.nodeType === 'declare' ? node.id : declareId)
    )
  }
  return displayRow
}

/** 按节点层级翻译类别字典 */
const getCategoryLabel = (node: AcceptanceNodeVO): string => {
  if (node.nodeType === 'project') return dictLabel('xiang_mu_lei_bie', node.category)
  if (node.nodeType === 'declare') return dictLabel('shen_bao_lei_bie', node.category)
  return detailTypeLabel(node.detailType)
}

/** 按节点层级翻译类型字典 */
const getTypeLabel = (node: AcceptanceNodeVO): string => {
  if (node.nodeType === 'project') return dictLabel('xiang_mu_lei_xing', node.source)
  if (node.nodeType === 'declare') return dictLabel('shen_bao_lei_xing', node.source)
  return node.source || ''
}


const loadData = async () => {
  loading.value = true
  try {
    const res = await getAcceptancePage({
      pageNum: pageNum.value,
      pageSize: pageSize.value,
      projectName: queryForm.projectName || undefined,
      projectCategory: queryForm.projectCategory || undefined,
      projectSource: queryForm.projectSource || undefined
    })
    tableData.value = (res.data.records || []).map((node) => toDisplay(node, node.id))
    // 保留用户已展开的层级：仅清理本次数据中不存在的节点标识，操作后刷新不再自动收起
    const validKeys = collectExpandableKeys(tableData.value)
    expandedKeys.value = new Set([...expandedKeys.value].filter((key) => validKeys.has(key)))
    total.value = res.data.total
  } finally {
    loading.value = false
  }
}

const handleQuery = () => {
  pageNum.value = 1
  loadData()
}

const handleReset = () => {
  queryForm.projectName = ''
  queryForm.projectCategory = ''
  queryForm.projectSource = ''
  pageNum.value = 1
  loadData()
}

/* ============ 格式化 ============ */
/** 施工状态文案，与施工管理保持一致 */
const buildStatusLabel = (status?: string): string => {
  if (status === 'COMPLETED') return '已完工'
  if (status === 'IN_PROGRESS') return '施工中'
  return '未开工'
}

/** 施工进度条颜色，与施工管理保持一致 */
const buildProgressColor = (status?: string): string => {
  if (status === 'COMPLETED') return '#67c23a'
  if (status === 'IN_PROGRESS') return '#22619e'
  return '#c0c4cc'
}

/**
 * 验收前置条件：
 *   1) 三级明细：只看自身施工状态，已完工 COMPLETED 即可验收，不要求项目整体发起验收
 *   2) 二级申报：三级明细全部验收完成后即可验收，不受施工管理完工影响
 *   3) 一级项目：项目级验收状态必须为 APPLYING（已在施工管理中点击项目级完工发起验收），
 *      且全部明细施工已完工（进度 100%）
 * 不满足条件时返回禁用提示文案；可验收时返回空字符串
 */
const acceptDisabledTip = (row: DisplayRow): string => {
  // 三级明细：自身施工已完工即可验收（项目可能还有其他明细在施工中）
  if (row.nodeType === 'detail') {
    if (row.buildStatus === 'COMPLETED') return ''
    return row.buildStatus === 'IN_PROGRESS'
      ? '该明细还在施工中，不能验收'
      : '该明细还未开工，不能验收'
  }
  // 二级申报：下辖三级明细全部验收完成才可验收
  if (row.nodeType === 'declare') {
    const totalCount = row.totalCount ?? 0
    const acceptedCount = row.acceptedCount ?? 0
    if (totalCount > 0 && acceptedCount >= totalCount) return ''
    return '此申报尚有明细未验收完成，不能验收'
  }
  // 一级项目：必须先在施工管理中点击"完工"，将项目级 acceptStatus 置为 APPLYING
  if (row.raw.projectAcceptStatus !== 'APPLYING') {
    return '请先在施工管理中点击完工，发起验收'
  }
  // 施工状态检查：一级项目需全部明细完工
  if (row.buildStatus === 'COMPLETED' && (row.buildPercent ?? 0) === 100) return ''
  if (row.buildStatus === 'COMPLETED') return '此项目尚有明细未完工，不能验收'
  return row.buildStatus === 'IN_PROGRESS'
    ? '此项目还在施工中，不能验收'
    : '此项目还未开工，不能验收'
}

const formatMoney = (value?: number): string => {
  if (value === null || value === undefined || Number.isNaN(Number(value))) return '-'
  return Number(value).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

/** 打开附件：预览或下载（MinIO 时效签名URL，禁止永久直链） */
const openFile = async (file: { bucket?: string; fileKey: string; fileName?: string }, download = false) => {
  if (!file?.fileKey) return
  const res = await getPresignUrl({
    bucket: file.bucket || 'archive-formal',
    fileKey: file.fileKey,
    fileName: file.fileName,
    download
  })
  window.open(res.data, '_blank')
}

/* ============ 查看弹窗 ============ */
const viewVisible = ref(false)
const viewRow = ref<DisplayRow | null>(null)

/** 查看页签：一级/二级/三级均包含 验收详情 / 立项 / 资金 / 施工 四个页签 */
const viewTab = ref<'accept' | 'approval' | 'fund' | 'construction'>('accept')
const viewTabDeclare = ref<'accept' | 'approval' | 'fund' | 'construction'>('accept')
const viewTabDetail = ref<'accept' | 'approval' | 'fund' | 'construction'>('accept')
/** 立项、资金、施工关联数据加载状态 */
const extraLoading = ref(false)
/** 立项页签数据：实时取自立项管理查看接口，保证与立项管理一致 */
const viewApproval = ref<ApprovalVO | null>(null)
/** 立项附件原始列表（含申报材料附件） */
const approvalAttachmentList = ref<ApprovalAttachmentVO[]>([])
/** 立项资料附件：仅整单级附件（declareId 为空），与立项管理一级查看一致 */
const viewApprovalAttachments = computed(() =>
  approvalAttachmentList.value.filter((item) => !item.declareId)
)
/** 二级立项页签：命中的申报节点 */
const viewApprovalDeclare = ref<ApprovalDeclareNode | null>(null)
/** 三级立项页签：命中的明细节点 */
const viewApprovalDetail = ref<ApprovalDetailNode | null>(null)
/** 资金页签数据：与资金管理对应层级查看一致 */
const viewFund = ref<FundNodeVO | null>(null)
/** 一级/二级施工数据：项目施工详情（含申报、明细进度与施工单位信息） */
const constructionView = ref<ConstructionNodeVO | null>(null)
/** 三级施工数据：明细最新施工记录（巡检、施工内容与附件） */
const constructionLog = ref<ConstructionLogVO | null>(null)
/** 三级巡检明细：该明细全部施工/巡检记录，倒序 */
const inspectionHistory = ref<ConstructionLogVO[]>([])
/** 一级施工页签：全部申报下的明细展平，一户一条 */
const constructionDetails = computed(() => {
  if (!constructionView.value?.children?.length) return []
  return constructionView.value.children.flatMap((declare) => declare.children || [])
})
/** 二级施工页签：取当前申报节点 */
const constructionDeclare = computed(() => {
  if (viewRow.value?.nodeType !== 'declare') return null
  return constructionView.value?.children?.find((item) => item.declareId === viewRow.value?.declareId) || null
})

/** 巡检状态文案，与施工管理保持一致 */
const inspectionLabel = (status?: string): string => {
  if (status === 'PASS') return '合格'
  if (status === 'FAIL') return '整改'
  return '-'
}

const viewTitle = computed(() => {
  if (viewRow.value?.nodeType === 'project') return '项目验收详情'
  if (viewRow.value?.nodeType === 'declare') return '申报验收详情'
  return '明细验收详情'
})

/**
 * 一级查看弹窗"验收情况"区域的数据：
 * 把 declare children 转成可展开的树形行（vtKind='declare' 一级，vtKind='detail' 二级）
 */
const viewAcceptRows = computed(() => {
  const declares = viewRow.value?.raw?.children || []
  return declares.map((declare) => ({
    vtKey: `vt_d_${declare.id}`,
    vtKind: 'declare' as const,
    id: declare.id,
    code: declare.code,
    name: declare.name,
    category: declare.category,
    source: declare.source,
    percent: declare.percent,
    acceptedCount: declare.acceptedCount,
    totalCount: declare.totalCount,
    children: (declare.children || []).map((detail) => ({
      vtKey: `vt_t_${detail.id}`,
      vtKind: 'detail' as const,
      id: detail.id,
      detailType: detail.detailType,
      code: detail.code,
      name: detail.name,
      // 明细表头"申报类别"列展示所属区划
      source: detail.source,
      category: '',
      acceptStatus: detail.acceptStatus,
      acceptanceAttachments: detail.acceptanceAttachments,
      hasChildren: false
    })),
    hasChildren: (declare.children || []).length > 0
  }))
})

/** 清空立项、资金、施工关联数据，避免切换节点时串数据 */
const resetExtraData = () => {
  viewApproval.value = null
  approvalAttachmentList.value = []
  viewApprovalDeclare.value = null
  viewApprovalDetail.value = null
  viewFund.value = null
  constructionView.value = null
  constructionLog.value = null
  inspectionHistory.value = []
}

/** 按层级加载立项 / 资金 / 施工页签数据，内容分别与对应模块同层级查看保持一致 */
const loadExtraData = async (row: DisplayRow) => {
  if (row.nodeType === 'project') {
    const [approvalRes, attachRes, fundRes, constructionRes] = await Promise.all([
      getApprovalDetail(row.approvalId),
      getApprovalAttachments(row.approvalId).catch(() => null),
      getConstructionProjectFund(row.approvalId),
      getConstructionDetail(row.approvalId)
    ])
    viewApproval.value = approvalRes.data
    approvalAttachmentList.value = attachRes?.data || []
    viewFund.value = fundRes.data
    constructionView.value = constructionRes.data
    return
  }
  if (row.nodeType === 'declare' && row.declareId) {
    const [approvalRes, fundRes, constructionRes] = await Promise.all([
      getApprovalDetail(row.approvalId),
      getConstructionDeclareFund(row.declareId),
      getConstructionDetail(row.approvalId)
    ])
    viewApproval.value = approvalRes.data
    viewApprovalDeclare.value =
      approvalRes.data.children?.find((item) => item.id === row.declareId) || null
    viewFund.value = fundRes.data
    constructionView.value = constructionRes.data
    return
  }
  if (row.nodeType === 'detail' && row.detailId) {
    const [approvalRes, fundRes, logRes, historyRes] = await Promise.all([
      getApprovalDetail(row.approvalId),
      getConstructionFundDetail(row.detailId),
      getDetailLog(row.detailId).catch(() => null),
      getDetailLogHistory(row.detailId).catch(() => null)
    ])
    viewApproval.value = approvalRes.data
    const declareNode = approvalRes.data.children?.find((item) => item.id === row.declareId)
    viewApprovalDetail.value =
      declareNode?.children?.find((item) => item.id === row.detailId) || null
    viewFund.value = fundRes.data
    constructionLog.value = logRes?.data || null
    inspectionHistory.value = historyRes?.data || []
  }
}

const openView = async (row: DisplayRow) => {
  viewRow.value = row
  viewTab.value = 'accept'
  viewTabDeclare.value = 'accept'
  viewTabDetail.value = 'accept'
  resetExtraData()
  viewVisible.value = true
  extraLoading.value = true
  try {
    await loadExtraData(row)
  } catch {
    ElMessage.error('立项、资金、施工数据加载失败')
  } finally {
    extraLoading.value = false
  }
}

/* ============ 立项/资金附件列表（查看弹窗） ============ */
/** 查看弹窗附件项：立项附件、申报材料附件、资金凭证附件、施工附件结构一致 */
interface ViewAttachItem {
  attachmentType?: string
  fileName?: string
  fileKey?: string
  bucket?: string
  remark?: string
  createTime?: string
}

const extraAttachVisible = ref(false)
const extraAttachTitle = ref('')
/** 附件类型字典：资金凭证 zi_jin_fu_jian_lei_xing，明细申报材料 fu_jian_lei_xing */
const extraAttachDictType = ref('zi_jin_fu_jian_lei_xing')
const extraAttachList = ref<ViewAttachItem[]>([])

const openExtraAttachList = (list: ViewAttachItem[], title: string, dictType: string) => {
  extraAttachList.value = list || []
  extraAttachTitle.value = title
  extraAttachDictType.value = dictType
  extraAttachVisible.value = true
}

/* ============ 施工页签：明细进度附件列表（与施工管理一致） ============ */
const constructionAttachVisible = ref(false)
const constructionAttachRow = ref<ConstructionLogVO | null>(null)

const openConstructionAttachments = (snapshot?: ConstructionLogVO | null) => {
  constructionAttachRow.value = snapshot || null
  constructionAttachVisible.value = true
}

/* ============ 验收记录附件列表 ============ */
const recordAttachVisible = ref(false)
const recordAttachList = ref<AcceptanceAttachmentVO[]>([])
const recordAttachTitle = ref('')

/** 打开某条验收记录的附件列表 */
const openRecordAttachments = (record: AcceptanceRecordVO) => {
  recordAttachList.value = record.attachments || []
  recordAttachTitle.value = `验收附件 — ${[record.acceptBy, record.acceptTime ? formatDate(record.acceptTime) : ''].filter(Boolean).join(' ')}`
  recordAttachVisible.value = true
}

/* ============ 编辑验收记录 ============ */
const recordEditVisible = ref(false)
const recordEditLoading = ref(false)
const recordEditId = ref('')
const recordEditRef = ref<FormInstance>()
const recordEditForm = reactive({
  acceptResult: '',
  acceptTime: '',
  acceptBy: '',
  remark: ''
})
const recordEditRules: FormRules = {
  acceptResult: [{ required: true, message: '请选择验收结果', trigger: 'change' }],
  acceptTime: [{ required: true, message: '请选择验收时间', trigger: 'change' }],
  acceptBy: [{ required: true, message: '请输入验收人', trigger: 'blur' }]
}
const recordEditAttachments = ref<AcceptFormAttachment[]>([])

/** 打开编辑验收记录弹窗，回填原记录数据与附件 */
const openRecordEdit = (record: AcceptanceRecordVO) => {
  if (!canAccept.value) {
    ElMessage.warning('无验收权限')
    return
  }
  recordEditId.value = record.id || ''
  recordEditForm.acceptResult = record.acceptResult || ''
  recordEditForm.acceptTime = record.acceptTime || nowDateTime()
  recordEditForm.acceptBy = record.acceptBy || ''
  recordEditForm.remark = record.remark || ''
  // 附件按 附件类型+备注 分组为卡片，每个卡片下挂多个文件
  const groups = new Map<string, AcceptFormAttachment>()
  for (const item of record.attachments || []) {
    const key = `${item.attachmentType || ''}|${item.remark || ''}`
    let card = groups.get(key)
    if (!card) {
      card = { attachmentType: item.attachmentType || '', remark: item.remark || '', files: [] }
      groups.set(key, card)
    }
    card.files.push({
      fileName: item.fileName || '',
      fileKey: item.fileKey,
      bucket: item.bucket || 'archive-formal',
      fileSize: item.fileSize
    })
  }
  recordEditAttachments.value = Array.from(groups.values())
  recordEditVisible.value = true
}

/** 添加一条验收资料附件（编辑弹窗） */
const addRecordEditAttachment = () => {
  recordEditAttachments.value.push({
    attachmentType: '',
    remark: '',
    files: []
  })
}

/** 删除一条验收资料附件（编辑弹窗，整卡删除） */
const removeRecordEditAttachment = (index: number) => {
  recordEditAttachments.value.splice(index, 1)
}

/** 删除编辑弹窗卡片内的单个附件文件 */
const removeRecordEditAttachmentFile = (cardIndex: number, fileIndex: number) => {
  recordEditAttachments.value[cardIndex]?.files.splice(fileIndex, 1)
}

/** 上传编辑弹窗的验收资料附件，返回 false 阻止组件自动上传；同一卡片可连续选择多个文件 */
const handleRecordEditUpload = async (file: File, index: number) => {
  const list = recordEditAttachments.value
  let card = list[index]
  if (!card) {
    card = { attachmentType: '', remark: '', files: [], uploading: true }
    list.push(card)
  } else {
    card.uploading = true
  }
  try {
    const res = await uploadFile(file)
    const data: FileUploadVO = res.data
    card.files.push({
      fileName: data.fileName,
      fileKey: data.fileKey,
      bucket: data.bucket,
      fileSize: data.fileSize
    })
  } finally {
    card.uploading = false
  }
  return false
}

/** 生成编辑弹窗附件行的上传前置回调 */
const uploadRecordEditBefore = (index: number) => (file: File) => handleRecordEditUpload(file, index)

/** 编辑保存后，在新数据中定位当前查看的节点并刷新查看弹窗 */
const refreshViewRow = () => {
  const target = viewRow.value
  if (!target) return
  let found: DisplayRow | undefined
  const walk = (list: DisplayRow[]) => {
    list.forEach((row) => {
      if (!found && row.nodeType === target.nodeType && row.nodeId === target.nodeId) {
        found = row
      }
      if (row.children?.length) walk(row.children)
    })
  }
  walk(tableData.value)
  if (found) viewRow.value = found
}

/** 提交编辑验收记录，附件整体替换，成功后刷新列表与查看弹窗 */
const handleRecordEditSubmit = async () => {
  if (!recordEditRef.value || !recordEditId.value) return
  try {
    await recordEditRef.value.validate()
  } catch {
    return
  }
  // 每个附件卡片下的多个文件展开为多条附件记录，共享该卡片的附件类型与备注
  const attachments = recordEditAttachments.value.flatMap((item) =>
    item.files.map((f) => ({
      attachmentType: item.attachmentType || undefined,
      fileName: f.fileName,
      fileKey: f.fileKey,
      bucket: f.bucket || 'archive-formal',
      fileSize: f.fileSize,
      remark: item.remark || undefined
    }))
  )
  recordEditLoading.value = true
  try {
    await updateRecord({
      id: recordEditId.value,
      acceptResult: recordEditForm.acceptResult,
      acceptTime: recordEditForm.acceptTime,
      acceptBy: recordEditForm.acceptBy.trim(),
      remark: recordEditForm.remark.trim() || undefined,
      attachments
    })
    ElMessage.success('验收记录已更新')
    recordEditVisible.value = false
    await loadData()
    refreshViewRow()
  } finally {
    recordEditLoading.value = false
  }
}

/* ============ 归档 ============ */
const archiveVisible = ref(false)
const archiveRow = ref<DisplayRow | null>(null)
const archiveSubmitting = ref(false)
const archiveFormRef = ref<FormInstance>()
const archiveForm = reactive({
  archiveNo: '',
  storageLocation: '',
  archiveTime: '',
  archiveBy: ''
})
const archiveFormRules: FormRules = {
  archiveBy: [{ required: true, message: '请输入归档人', trigger: 'blur' }]
}

const handleArchive = async (row: DisplayRow) => {
  if (!canArchive.value) {
    ElMessage.warning('无归档权限')
    return
  }
  // 前端门禁：验收进度必须 100%
  if ((row.raw.percent ?? 0) < 100) {
    ElMessage.warning(
      `项目尚有 ${(row.raw.totalCount || 0) - (row.raw.acceptedCount || 0)} 条明细未完成验收，不可归档`
    )
    return
  }
  archiveRow.value = row
  // 表单默认值：归档人取当前登录用户名，归档时间取当前时间，档案编号/存储位置留空让用户填
  archiveForm.archiveNo = ''
  archiveForm.storageLocation = ''
  const now = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  archiveForm.archiveTime = `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())} ${pad(now.getHours())}:${pad(now.getMinutes())}:${pad(now.getSeconds())}`
  archiveForm.archiveBy = userStore.userInfo?.username || ''
  archiveVisible.value = true
  // 重置校验状态
  await Promise.resolve()
  archiveFormRef.value?.clearValidate()
}

const submitArchive = async () => {
  if (!archiveRow.value) return
  if (!archiveFormRef.value) return
  try {
    await archiveFormRef.value.validate()
  } catch {
    return
  }
  archiveSubmitting.value = true
  try {
    await archive({
      approvalId: archiveRow.value.approvalId,
      archiveNo: archiveForm.archiveNo || undefined,
      storageLocation: archiveForm.storageLocation || undefined,
      archiveTime: archiveForm.archiveTime || undefined,
      archiveBy: archiveForm.archiveBy.trim(),
      archiveName: archiveRow.value.name,
      remark: '验收完成归档'
    })
    ElMessage.success('归档成功')
    archiveVisible.value = false
    loadData()
  } catch (e: unknown) {
    const msg = (e as { message?: string })?.message || '归档失败，请稍后重试'
    ElMessage.error(msg)
  } finally {
    archiveSubmitting.value = false
  }
}

/* ============ 三级明细验收 ============ */
const acceptVisible = ref(false)
const acceptLoading = ref(false)
const acceptFormRef = ref<FormInstance>()
const acceptRow = ref<DisplayRow | null>(null)
const acceptForm = reactive({
  acceptResult: '',
  acceptTime: '',
  acceptBy: '',
  remark: ''
})
const acceptRules = computed<FormRules>(() => ({
  acceptResult: [{ required: true, message: '请选择验收结果', trigger: 'change' }],
  acceptTime: [{ required: true, message: '请选择验收时间', trigger: 'change' }],
  acceptBy: [{ required: true, message: '请输入验收人', trigger: 'blur' }]
}))

/** 验收弹窗标题：一级项目 / 二级申报 / 三级明细 */
const acceptTitle = computed(() => {
  if (acceptRow.value?.nodeType === 'project') return '项目验收'
  if (acceptRow.value?.nodeType === 'declare') return '申报验收'
  return '明细验收'
})

/** 附件卡片中的单个文件 */
interface AcceptFormFile {
  fileName: string
  fileKey: string
  bucket?: string
  fileSize?: number
}

/** 验收资料附件表单项：一个附件类型（卡片）下可挂多个文件 */
interface AcceptFormAttachment {
  attachmentType?: string
  remark?: string
  files: AcceptFormFile[]
  /** 是否有文件正在上传 */
  uploading?: boolean
}
const acceptAttachments = ref<AcceptFormAttachment[]>([])

/** 当前时间（yyyy-MM-dd HH:mm:ss），验收时间默认值 */
const nowDateTime = (): string => {
  const d = new Date()
  const pad = (n: number): string => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
}

/** 添加一条验收资料附件 */
const addAcceptAttachment = () => {
  acceptAttachments.value.push({
    attachmentType: '',
    remark: '',
    files: []
  })
}

/** 删除一条验收资料附件（整卡删除） */
const removeAcceptAttachment = (index: number) => {
  acceptAttachments.value.splice(index, 1)
}

/** 删除卡片内的单个附件文件 */
const removeAcceptAttachmentFile = (cardIndex: number, fileIndex: number) => {
  acceptAttachments.value[cardIndex]?.files.splice(fileIndex, 1)
}

/** 上传验收资料附件，返回 false 阻止组件自动上传；同一卡片可连续选择多个文件 */
const handleAcceptAttachmentUpload = async (file: File, index: number) => {
  const list = acceptAttachments.value
  let card = list[index]
  if (!card) {
    card = { attachmentType: '', remark: '', files: [], uploading: true }
    list.push(card)
  } else {
    card.uploading = true
  }
  try {
    const res = await uploadFile(file)
    const data: FileUploadVO = res.data
    card.files.push({
      fileName: data.fileName,
      fileKey: data.fileKey,
      bucket: data.bucket,
      fileSize: data.fileSize
    })
  } finally {
    card.uploading = false
  }
  return false
}

/** 生成指定附件卡片的上传前置回调 */
const uploadAcceptBefore = (index: number) => (file: File) => handleAcceptAttachmentUpload(file, index)

const openAcceptForm = (row: DisplayRow) => {
  if (!canAccept.value) {
    ElMessage.warning('无验收权限')
    return
  }
  // 业务约束：施工状态必须为已完工（施工中、未开工均不可验收）
  const disabledTip = acceptDisabledTip(row)
  if (disabledTip) {
    ElMessage.warning(disabledTip)
    return
  }
  acceptRow.value = row
  acceptForm.acceptResult = ''
  acceptForm.acceptTime = nowDateTime()
  acceptForm.acceptBy = ''
  acceptForm.remark = ''
  acceptAttachments.value = []
  acceptVisible.value = true
}

const handleAcceptSubmit = async () => {
  if (!acceptFormRef.value || !acceptRow.value) return
  try {
    await acceptFormRef.value.validate()
  } catch {
    return
  }
  // 每个附件卡片下的多个文件展开为多条附件记录，共享该卡片的附件类型与备注
  const attachments = acceptAttachments.value.flatMap((item) =>
    item.files.map((f) => ({
      attachmentType: item.attachmentType || undefined,
      fileName: f.fileName,
      fileKey: f.fileKey,
      bucket: f.bucket || 'archive-formal',
      fileSize: f.fileSize,
      remark: item.remark || undefined
    }))
  )
  acceptLoading.value = true
  try {
    if (acceptRow.value.nodeType === 'detail') {
      await acceptDetail({
        approvalId: acceptRow.value.approvalId,
        detailId: acceptRow.value.detailId!,
        acceptBy: acceptForm.acceptBy.trim(),
        acceptResult: acceptForm.acceptResult,
        acceptTime: acceptForm.acceptTime,
        remark: acceptForm.remark.trim() || undefined,
        attachments
      })
    } else {
      // 一级项目 / 二级申报：批量验收该节点下全部明细
      await acceptNode({
        approvalId: acceptRow.value.approvalId,
        nodeType: acceptRow.value.nodeType,
        declareId: acceptRow.value.nodeType === 'declare' ? acceptRow.value.declareId : undefined,
        acceptBy: acceptForm.acceptBy.trim(),
        acceptResult: acceptForm.acceptResult,
        acceptTime: acceptForm.acceptTime,
        remark: acceptForm.remark.trim() || undefined,
        attachments
      })
    }
    ElMessage.success('验收成功')
    acceptVisible.value = false
    loadData()
  } finally {
    acceptLoading.value = false
  }
}

onMounted(async () => {
  await loadDicts()
  await loadData()
})
</script>

<style scoped>
.acceptance-page {
  padding: 0 16px 16px;
}

.query-card {
  margin-bottom: 12px;
}

/* 筛选项与查询/刷新按钮强制同一行 */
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
.query-form :deep(.el-select) {
  width: 100%;
}

.query-form :deep(.query-item--actions) {
  flex: 0 0 auto;
  margin-right: 0;
}

.acceptance-table {
  margin-top: 4px;
}

/* 收紧单元格左右内边距，窄列下尽量完整展示标题与内容 */
.acceptance-table :deep(.el-table .cell) {
  padding-left: 8px;
  padding-right: 8px;
}

/* 操作按钮紧凑排列，避免窄列换行 */
.acceptance-table :deep(.action-buttons) {
  display: flex;
  flex-wrap: nowrap;
  align-items: center;
  gap: 8px;
}

.acceptance-table :deep(.action-buttons .el-button) {
  margin-left: 0;
}

/* 验收按钮外层容器：禁用态按钮悬浮时仍能触发提示 */
.acceptance-table :deep(.accept-btn-wrap) {
  display: inline-flex;
  align-items: center;
}

.acceptance-table :deep(.el-table__header th:first-child .cell) {
  padding-left: 32px;
}

/* 冻结的操作列：补左侧分割线与悬浮阴影，横向滚动时与左侧列区分 */
.acceptance-table :deep(.el-table-fixed-column--right) {
  border-left: 1px solid #ebeef5;
  box-shadow: -6px 0 8px -8px rgba(0, 0, 0, 0.25);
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
  color: var(--el-color-primary, #22619e);
  margin-left: 15px;
}

.tree-toggle--detail {
  margin-left: 15px;
}

.tree-toggle .el-icon {
  font-size: 14px;
  transition: transform 0.2s;
}

.tree-toggle .el-icon svg {
  stroke: currentColor;
  stroke-width: 3;
  stroke-linejoin: round;
}

.tree-toggle .el-icon.is-expanded {
  transform: rotate(90deg);
}

.tree-code {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tree-code--detail {
  padding-left: 6px;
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

/* 三级明细行：浅蓝左条 + 12px 常规字 + 浅灰文字色 */
.acceptance-table :deep(.accept-detail-row) {
  font-size: 12px;
  font-weight: 400;
  color: #6b7c8c;
}

.acceptance-table :deep(.accept-detail-row > td:first-child) {
  box-shadow: inset 4px 0 0 #b3d4ef;
}

/* 一级项目行：深蓝左条 + 14px 加粗 + 近黑文字色 */
.acceptance-table :deep(.acceptance-row-l1) {
  font-size: 14px;
  font-weight: 600;
  color: #1f2d3d;
}

.acceptance-table :deep(.acceptance-row-l1 > td:first-child) {
  box-shadow: inset 4px 0 0 #22619e;
}

/* 二级申报行：中蓝左条 + 13px 半粗 + 中灰文字色 */
.acceptance-table :deep(.acceptance-row-l2) {
  font-size: 13px;
  font-weight: 500;
  color: #3a4a5a;
}

.acceptance-table :deep(.acceptance-row-l2 > td:first-child) {
  box-shadow: inset 4px 0 0 #5a9bd8;
}

/* 可展开行整行可点击：鼠标悬浮显示手型 */
.acceptance-table :deep(.acceptance-row-expandable) {
  cursor: pointer;
}

.acceptance-table :deep(.acceptance-row-expandable:hover > td) {
  background-color: var(--el-fill-color-light, #f5f7fa);
}

/* 施工状态列：状态标签 + 进度条 + 分子/分母（与施工管理一致） */
.status-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}

.status-tag {
  flex: none;
  padding: 0 4px;
  height: 20px;
  line-height: 20px;
  border-radius: 3px;
  font-size: 12px;
}

.status-tag--NOT_STARTED {
  color: #909399;
  background: #f4f4f5;
}

.status-tag--IN_PROGRESS {
  color: #22619e;
  background: #eef4fb;
}

.status-tag--COMPLETED {
  color: #67c23a;
  background: #f0f9eb;
}

/* 巡检整改（FAIL）与暂停施工（SUSPENDED）状态标签 */
.status-tag--FAIL {
  color: #f56c6c;
  background: #fef0f0;
}

.status-tag--SUSPENDED {
  color: #e6a23c;
  background: #fdf6ec;
}

.status-progress {
  flex: 1;
  min-width: 36px;
}

.status-fraction {
  flex: none;
  min-width: 28px;
  text-align: right;
  color: #606266;
  font-weight: 600;
}

/* 三级明细类型图标 */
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

.pagination {
  margin-top: 12px;
  justify-content: flex-end;
}

/* 附件文件名样式 */
.record-attachment {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-bottom: 2px;
}

.attachment-file-name {
  color: var(--el-color-primary, #22619e);
  cursor: pointer;
  max-width: 180px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.attachment-file-name:hover {
  text-decoration: underline;
}

.upload-file-download {
  color: #22619e;
  cursor: pointer;
}

.upload-file-download:hover {
  color: #22619e;
}

.attachment-file-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}

.attachment-file-download {
  color: #22619e;
  cursor: pointer;
}

.attachment-file-download:hover {
  color: #22619e;
}

.declare-no-attachment-text {
  color: #c0c4cc;
}

/* 验收情况树形表格单元格：图标 + 编号强制同一行 */
.accept-tree-cell {
  display: inline-flex;
  align-items: center;
  flex-wrap: nowrap;
  white-space: nowrap;
  gap: 4px;
  vertical-align: middle;
  /* 不强制撑满，让 Element Plus 内置树形展开箭头 + 缩进 与本容器共存于同一行 */
  width: auto;
  max-width: 100%;
  min-width: 0;
}

.accept-tree-kind--declare {
  color: var(--el-color-primary, #22619e);
  font-size: 14px;
  flex-shrink: 0;
}

.accept-tree-cell .detail-type-icon {
  flex-shrink: 0;
}

.accept-tree-cell__text {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  vertical-align: middle;
}

/* 验收弹窗中的目标信息 */
.accept-target {
  margin-bottom: 16px;
}

.accept-target :deep(.el-descriptions__label),
.accept-target :deep(.el-descriptions__content) {
  padding: 8px 12px;
}

/* 验收资料附件：标题 + 添加附件 */
.attachment-section-header {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 18px 0 12px;
}

.attachment-section-title {
  color: #303133;
  font-size: 14px;
  font-weight: 600;
}

.attachment-section-header::after {
  content: '';
  flex: 1;
  height: 1px;
  background: #e4e7ed;
}

.attachment-empty {
  margin-bottom: 12px;
  padding: 12px;
  border: 1px dashed #dcdfe6;
  border-radius: 4px;
  color: #909399;
  font-size: 12px;
  text-align: center;
}

/* 验收资料附件卡片 */
.attachment-card {
  margin-bottom: 12px;
  border: 1px solid #ebeef5;
  border-radius: 4px;
  overflow: hidden;
}

.attachment-card-header {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  background: #f5f7fa;
  border-bottom: 1px solid #ebeef5;
}

.attachment-index {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  background: var(--el-color-primary, #22619e);
  color: #ffffff;
  font-size: 11px;
}

.attachment-card-title {
  flex: 1;
  color: #303133;
  font-size: 13px;
  font-weight: 600;
}

.attachment-card-body {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
  padding: 12px;
}

.attachment-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.attachment-field-label {
  color: #606266;
  font-size: 12px;
}

/* 上传控件撑满所在列，虚线框与下拉框等宽 */
.attachment-field :deep(.el-upload) {
  display: block;
  width: 100%;
}

.upload-trigger {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  width: 100%;
  height: 32px;
  border: 1px dashed #dcdfe6;
  border-radius: 4px;
  color: #606266;
  font-size: 12px;
  cursor: pointer;
  transition: border-color 0.2s, color 0.2s;
}

.upload-trigger:hover {
  border-color: var(--el-color-primary, #22619e);
  color: var(--el-color-primary, #22619e);
}

.upload-file-item {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 4px 8px;
  border: 1px solid #e4e7ed;
  border-radius: 4px;
  background: #ffffff;
  font-size: 12px;
}

.upload-file-icon {
  flex-shrink: 0;
  color: #909399;
}

.upload-file-name {
  flex: 1;
  overflow: hidden;
  color: #606266;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* ============ 简洁进度条（图1样式：蓝色填充条 + 右侧 N/M 分数） ============ */
.simple-progress {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
}

.simple-progress__bar {
  flex: 1;
  height: 8px;
  min-width: 40px;
  background-color: #e9ebf0;
  border-radius: 4px;
  overflow: hidden;
}

.simple-progress__fill {
  height: 100%;
  background-color: var(--el-color-primary, #22619e);
  border-radius: 4px;
  transition: width 0.3s ease;
}

.simple-progress__score {
  flex-shrink: 0;
  font-size: 12px;
  font-weight: 500;
  color: #606266;
  font-variant-numeric: tabular-nums;
}

/* 弹窗内 descriptions 场景：间距紧一点 */
.simple-progress--inline {
  gap: 6px;
}

.simple-progress--inline .simple-progress__bar {
  height: 6px;
}
</style>

<!-- 验收管理查看弹窗全局样式（el-dialog 挂 body，需单独 style 无 scoped） -->
<!-- 固定高度方案：弹窗整体占满视口，内容区独立滚动 -->
<style>
.accept-view-dialog {
  height: 100vh !important;
  margin-top: 0 !important;
  margin-bottom: 0 !important;
  top: 0 !important;
  display: flex !important;
  flex-direction: column !important;
}

.accept-view-dialog .el-dialog__header,
.accept-view-dialog .el-dialog__footer {
  flex: none !important;
}

.accept-view-dialog .el-dialog__body {
  flex: 1 !important;
  min-height: 0 !important;
  overflow-y: auto !important;
}

/* 验收弹窗：隐藏 el-row 栅格负边距在底部产生的横向滚动条 */
.acceptance-form-dialog .el-dialog__body {
  overflow-x: hidden !important;
}

/* 一级查看验收详情页签点击编辑打开的弹窗：隐藏底部横向滚动条 */
.acceptance-record-edit-dialog .el-dialog__body {
  overflow-x: hidden !important;
}
</style>
