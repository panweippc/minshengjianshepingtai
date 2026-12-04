package com.msjs.project.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.msjs.project.common.BizException;
import com.msjs.project.common.Constants;
import com.msjs.project.common.LoginUser;
import com.msjs.project.common.PageVO;
import com.msjs.project.common.UserContext;
import com.msjs.project.dto.FundAttachmentDTO;
import com.msjs.project.dto.FundSaveDTO;
import com.msjs.project.dto.FundUpdateDTO;
import com.msjs.project.entity.BaseFacilityAttachment;
import com.msjs.project.entity.Declaration;
import com.msjs.project.entity.DeclarationAttachment;
import com.msjs.project.entity.DeclarationHousehold;
import com.msjs.project.entity.DeclarationPublicFacility;
import com.msjs.project.entity.HouseholdAttachment;
import com.msjs.project.entity.ProjectApproval;
import com.msjs.project.entity.ProjectApprovalAttachment;
import com.msjs.project.entity.ProjectApprovalDeclare;
import com.msjs.project.entity.ProjectApprovalDetail;
import com.msjs.project.entity.ProjectArchive;
import com.msjs.project.entity.ProjectFund;
import com.msjs.project.entity.ProjectFundAttachment;
import com.msjs.project.entity.SysRegion;
import com.msjs.project.mapper.BaseFacilityAttachmentMapper;
import com.msjs.project.mapper.DeclarationAttachmentMapper;
import com.msjs.project.mapper.DeclarationHouseholdMapper;
import com.msjs.project.mapper.DeclarationMapper;
import com.msjs.project.mapper.DeclarationPublicFacilityMapper;
import com.msjs.project.mapper.HouseholdAttachmentMapper;
import com.msjs.project.mapper.ProjectApprovalAttachmentMapper;
import com.msjs.project.mapper.ProjectApprovalDeclareMapper;
import com.msjs.project.mapper.ProjectApprovalDetailMapper;
import com.msjs.project.mapper.ProjectApprovalMapper;
import com.msjs.project.mapper.ProjectArchiveMapper;
import com.msjs.project.mapper.ProjectFundAttachmentMapper;
import com.msjs.project.mapper.ProjectFundMapper;
import com.msjs.project.mapper.SysRegionMapper;
import com.msjs.project.service.ProjectFundService;
import com.msjs.project.vo.FundMaterialAttachmentVO;
import com.msjs.project.vo.FundNodeVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 资金管理服务实现
 * 树形结构：立项项目（一级） → 申报内容（二级） → 农户/设施明细（三级）
 * 资金口径：一级登记上级拨付金额，二级/三级向下拨付；一级结余 = 上级拨付 - 二级下拨合计
 */
@Service
@RequiredArgsConstructor
public class ProjectFundServiceImpl implements ProjectFundService {

    private final ProjectApprovalMapper approvalMapper;
    private final ProjectApprovalDeclareMapper declareMapper;
    private final ProjectApprovalDetailMapper detailMapper;
    private final ProjectApprovalAttachmentMapper approvalAttachmentMapper;
    private final ProjectFundMapper fundMapper;
    private final ProjectFundAttachmentMapper fundAttachmentMapper;
    private final HouseholdAttachmentMapper householdAttachmentMapper;
    private final BaseFacilityAttachmentMapper facilityAttachmentMapper;
    private final DeclarationAttachmentMapper declarationAttachmentMapper;
    private final DeclarationHouseholdMapper declarationHouseholdMapper;
    private final DeclarationMapper declarationMapper;
    private final DeclarationPublicFacilityMapper declarationPublicFacilityMapper;
    private final SysRegionMapper regionMapper;
    private final ProjectArchiveMapper archiveMapper;

    @Override
    public PageVO<FundNodeVO> page(long pageNum, long pageSize, String projectName,
                                   String projectCategory, String projectSource) {
        Page<ProjectApproval> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<ProjectApproval> wrapper = new LambdaQueryWrapper<>();
        // 数据来源：立项管理中审核通过的项目
        // 已办结项目（资金台账锁定）不再在资金管理中显示；允许 null（未设置过状态视为 NORMAL）
        wrapper.eq(ProjectApproval::getStatus, Constants.APPROVAL_STATUS_APPROVED)
                .and(w -> w.isNull(ProjectApproval::getFundStatus)
                        .or()
                        .ne(ProjectApproval::getFundStatus, Constants.APPROVAL_FUND_FINISHED))
                .like(isNotBlank(projectName), ProjectApproval::getProjectName, trimToNull(projectName))
                .eq(isNotBlank(projectCategory), ProjectApproval::getProjectCategory, projectCategory)
                .eq(isNotBlank(projectSource), ProjectApproval::getProjectType, projectSource)
                .orderByDesc(ProjectApproval::getSubmitTime);
        applyApprovalRegionScope(wrapper);
        Page<ProjectApproval> result = approvalMapper.selectPage(page, wrapper);

        List<ProjectApproval> approvals = result.getRecords();
        List<FundNodeVO> nodes = approvals.isEmpty()
                ? Collections.emptyList()
                : buildTree(approvals);

        PageVO<FundNodeVO> vo = new PageVO<>();
        vo.setRecords(nodes);
        vo.setTotal(result.getTotal());
        vo.setPageNum(result.getCurrent());
        vo.setPageSize(result.getSize());
        return vo;
    }

    @Override
    public FundNodeVO approvalDetail(Long approvalId) {
        ProjectApproval approval = approvalMapper.selectById(approvalId);
        if (approval == null) {
            throw new BizException("立项信息不存在或已被删除");
        }

        // 直接复用资金树与项目级流水组装逻辑，与资金管理“项目资金”页签保持一致
        FundNodeVO result = buildTree(Collections.singletonList(approval)).get(0);
        result.setRecords(listRecords(Constants.FUND_NODE_APPROVAL, approvalId));
        return result;
    }

    @Override
    public FundNodeVO declareDetail(Long declareId) {
        ProjectApprovalDeclare declare = declareMapper.selectById(declareId);
        if (declare == null) {
            throw new BizException("申报内容不存在或已被删除");
        }
        ProjectApproval approval = approvalMapper.selectById(declare.getApprovalId());
        if (approval == null) {
            throw new BizException("立项信息不存在或已被删除");
        }

        // 直接复用资金树与二级流水组装逻辑，与资金管理“事项申报资金”页签保持一致
        FundNodeVO root = buildTree(Collections.singletonList(approval)).get(0);
        FundNodeVO result = root.getChildren().stream()
                .filter(item -> declareId.equals(item.getId()))
                .findFirst()
                .orElseThrow(() -> new BizException("申报内容不存在或已被删除"));
        result.setRecords(listRecords(Constants.FUND_NODE_DECLARE, declareId));
        return result;
    }

    @Override
    public FundNodeVO detail(Long detailId) {
        ProjectApprovalDetail detail = detailMapper.selectById(detailId);
        if (detail == null) {
            throw new BizException("申报明细不存在或已被删除");
        }
        ProjectApprovalDeclare declare = declareMapper.selectById(detail.getDeclareId());
        if (declare == null) {
            throw new BizException("申报内容不存在或已被删除");
        }
        ProjectApproval approval = approvalMapper.selectById(declare.getApprovalId());
        if (approval == null) {
            throw new BizException("立项信息不存在或已被删除");
        }

        // 直接复用资金树与流水组装逻辑，保证施工管理看到的数据与资金管理三级查看一致
        FundNodeVO root = buildTree(Collections.singletonList(approval)).get(0);
        FundNodeVO result = root.getChildren().stream()
                .flatMap(item -> item.getChildren().stream())
                .filter(item -> detailId.equals(item.getId()))
                .findFirst()
                .orElseThrow(() -> new BizException("申报明细不存在或已被删除"));
        result.setRecords(listRecords(Constants.FUND_NODE_DETAIL, detailId));
        return result;
    }

    @Override
    public List<ProjectFund> listRecords(String nodeType, Long nodeId) {
        LambdaQueryWrapper<ProjectFund> wrapper = new LambdaQueryWrapper<>();
        if (Constants.FUND_NODE_APPROVAL.equals(nodeType)) {
            wrapper.eq(ProjectFund::getApprovalId, nodeId)
                    .isNull(ProjectFund::getDeclareId);
        } else if (Constants.FUND_NODE_DECLARE.equals(nodeType)) {
            // 二级资金流水仅展示向该申报下拨的记录（三级明细下拨在“申报明细”页签展示）
            wrapper.eq(ProjectFund::getDeclareId, nodeId)
                    .eq(ProjectFund::getNodeLevel, Constants.FUND_LEVEL_DECLARE);
        } else if (Constants.FUND_NODE_DETAIL.equals(nodeType)) {
            wrapper.eq(ProjectFund::getDetailId, nodeId);
        } else {
            throw new BizException("节点类型不正确");
        }
        wrapper.orderByDesc(ProjectFund::getCreateTime).orderByDesc(ProjectFund::getId);
        List<ProjectFund> records = fundMapper.selectList(wrapper);
        fillAttachments(records);
        // 归档只读控制：项目归档后，归档时间之前产生的资金流水不可编辑；归档后新增的流水仍可编辑
        markEditable(records);
        return records;
    }

    /**
     * 标记资金流水是否可编辑
     * 业务约束：验收管理归档后，归档时间之前产生的资金流水只读；归档之后新增的流水可继续编辑修改
     * 注：createTime 是业务发生时间（由页面填写，只精确到日期），insertTime 才是真正落库的精确时间，
     *     因此此处用 insertTime 与归档时间对比，避免归档当天新增的流水被误判为只读。
     */
    private void markEditable(List<ProjectFund> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        Set<Long> approvalIds = records.stream()
                .map(ProjectFund::getApprovalId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, LocalDateTime> archiveTimeMap = new HashMap<>();
        if (!approvalIds.isEmpty()) {
            List<ProjectArchive> archives = archiveMapper.selectList(
                    new LambdaQueryWrapper<ProjectArchive>()
                            .in(ProjectArchive::getApprovalId, approvalIds));
            for (ProjectArchive archive : archives) {
                if (archive.getApprovalId() != null && archive.getCreateTime() != null) {
                    // 同一项目多次归档时，后面的覆盖前面的（取最新归档时间）
                    archiveTimeMap.put(archive.getApprovalId(), archive.getCreateTime());
                }
            }
        }
        for (ProjectFund record : records) {
            LocalDateTime archiveTime = archiveTimeMap.get(record.getApprovalId());
            // 优先用真正的入库时间 insertTime，回退到 createTime（兼容历史数据）
            LocalDateTime compareTime = record.getInsertTime() != null
                    ? record.getInsertTime()
                    : record.getCreateTime();
            boolean editable = archiveTime == null
                    || compareTime == null
                    || !compareTime.isBefore(archiveTime); // 等于归档时间也可编辑，边界更宽松
            record.setEditable(editable);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void save(FundSaveDTO dto) {
        ProjectApproval approval = approvalMapper.selectById(dto.getApprovalId());
        if (approval == null) {
            throw new BizException("立项信息不存在或已被删除");
        }
        // 业务约束：仅审核通过的立项可进行资金拨付
        if (!Constants.APPROVAL_STATUS_APPROVED.equals(approval.getStatus())) {
            throw new BizException("仅审核通过的立项可进行资金拨付");
        }
        // 业务约束：资金台账已办结时锁定，不可新增拨付/调整记录
        if (Constants.APPROVAL_FUND_FINISHED.equals(approval.getFundStatus())) {
            throw new BizException("本项目资金业务已办结，台账已锁定，不可新增拨付/调整记录");
        }

        ProjectFund fund = new ProjectFund();
        fund.setApprovalId(approval.getId());
        fund.setFundType(trimToNull(dto.getFundType()));
        fund.setFundSource(trimToNull(dto.getFundSource()));
        fund.setAmount(dto.getAmount());
        fund.setRemark(trimToNull(dto.getRemark()));
        // 操作人、时间由页面人工填写，直接落库用于资金流水展示
        fund.setCreateBy(dto.getOperator().trim());
        fund.setCreateTime(dto.getOperateTime());
        // 入库时间由系统自动写入，精确到秒，用于归档只读判定（createTime 是业务时间，只精确到日期）
        fund.setInsertTime(LocalDateTime.now());

        String nodeType = dto.getNodeType();
        if (Constants.FUND_NODE_APPROVAL.equals(nodeType)) {
            // 一级：上级资金登记
            fund.setNodeLevel(Constants.FUND_LEVEL_APPROVAL);
            if (fund.getFundType() == null) {
                throw new BizException("资金类型不能为空");
            }
            if (fund.getFundSource() == null) {
                throw new BizException("资金来源不能为空");
            }
        } else if (Constants.FUND_NODE_DECLARE.equals(nodeType)) {
            // 二级：向申报内容下拨，累计下拨不得超过一级登记金额
            ProjectApprovalDeclare declare = requireDeclare(dto.getDeclareId(), approval.getId());
            if (fund.getFundType() == null) {
                throw new BizException("下拨类型不能为空");
            }
            BigDecimal available = sumByLevel(approval.getId(), Constants.FUND_LEVEL_APPROVAL, null)
                    .subtract(sumByLevel(approval.getId(), Constants.FUND_LEVEL_DECLARE, null));
            checkAvailable(available, dto.getAmount());
            fund.setNodeLevel(Constants.FUND_LEVEL_DECLARE);
            fund.setDeclareId(declare.getId());
        } else if (Constants.FUND_NODE_DETAIL.equals(nodeType)) {
            // 三级：向农户/设施明细下拨，累计下拨不得超过所属申报的二级下拨金额
            ProjectApprovalDetail detail = requireDetail(dto, approval.getId());
            if (fund.getFundType() == null) {
                throw new BizException("下拨类型不能为空");
            }
            BigDecimal available = sumByLevel(approval.getId(), Constants.FUND_LEVEL_DECLARE, detail.getDeclareId())
                    .subtract(sumByLevel(approval.getId(), Constants.FUND_LEVEL_DETAIL, detail.getDeclareId()));
            checkAvailable(available, dto.getAmount());
            fund.setNodeLevel(Constants.FUND_LEVEL_DETAIL);
            fund.setDeclareId(detail.getDeclareId());
            fund.setDetailId(detail.getId());
        } else {
            throw new BizException("节点类型不正确");
        }
        fundMapper.insert(fund);
        saveAttachments(fund.getId(), dto.getAttachments());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(FundUpdateDTO dto) {
        ProjectFund fund = fundMapper.selectById(dto.getId());
        if (fund == null) {
            throw new BizException("资金流水不存在或已被删除");
        }
        // 业务约束：资金台账已办结时锁定，不可新增拨付/调整记录
        ProjectApproval approval = approvalMapper.selectById(fund.getApprovalId());
        if (approval != null
                && Constants.APPROVAL_FUND_FINISHED.equals(approval.getFundStatus())) {
            throw new BizException("本项目资金业务已办结，台账已锁定，不可调整资金流水");
        }
        // 业务约束：项目已归档时，归档时间之前产生的资金流水只读，仅归档后新增的流水可修改
        // 注：用 insertTime（真正落库时间，精确到秒）对比，避免归档当天新增流水因业务时间只到 0 点被误判
        ProjectArchive archive = archiveMapper.selectOne(
                new LambdaQueryWrapper<ProjectArchive>()
                        .eq(ProjectArchive::getApprovalId, fund.getApprovalId())
                        .orderByDesc(ProjectArchive::getCreateTime)
                        .last("limit 1"));
        if (archive != null && archive.getCreateTime() != null) {
            LocalDateTime compareTime = fund.getInsertTime() != null
                    ? fund.getInsertTime()
                    : fund.getCreateTime();
            if (compareTime == null || compareTime.isBefore(archive.getCreateTime())) {
                throw new BizException("该项目已归档，归档前的资金流水不可修改");
            }
        }
        // 节点定位字段以现有记录为准，前端不允许修改（避免破坏余额校验链路）
        BigDecimal originalAmount = fund.getAmount() == null ? BigDecimal.ZERO : fund.getAmount();
        Integer nodeLevelRaw = fund.getNodeLevel();
        if (nodeLevelRaw == null) {
            throw new BizException("资金流水节点层级异常");
        }
        int nodeLevel = nodeLevelRaw;
        Long approvalId = fund.getApprovalId();
        Long declareId = fund.getDeclareId();

        // 一级资金登记：fundType 改成非拨付时会从"登记合计"中剔除，允许；改小时不能让已下拨合计超过新登记值
        if (nodeLevel == Constants.FUND_LEVEL_APPROVAL && dto.getAmount() != null
                && dto.getAmount().compareTo(originalAmount) < 0
                && Constants.FUND_TYPE_PAYOUT.equals(fund.getFundType())) {
            BigDecimal declareTotal = sumByLevel(approvalId, Constants.FUND_LEVEL_DECLARE, null);
            BigDecimal detailTotal = sumByLevel(approvalId, Constants.FUND_LEVEL_DETAIL, null);
            BigDecimal totalDown = declareTotal.add(detailTotal);
            if (totalDown.compareTo(dto.getAmount()) > 0) {
                throw new BizException(
                        "修改后的登记金额（" + money(dto.getAmount()) + " 元）不得小于已下拨合计（" + money(totalDown) + " 元）");
            }
        }

        // 二级/三级下拨：检查修改后不得超过可用额度
        if (dto.getAmount() != null && dto.getAmount().compareTo(originalAmount) > 0) {
            if (nodeLevel == Constants.FUND_LEVEL_DECLARE) {
                // 可用 = 上级登记 − 同级其他二级下拨
                BigDecimal registered = sumByLevel(approvalId, Constants.FUND_LEVEL_APPROVAL, null);
                BigDecimal otherDeclare = sumByLevel(approvalId, Constants.FUND_LEVEL_DECLARE, null).subtract(originalAmount);
                BigDecimal available = registered.subtract(otherDeclare);
                if (dto.getAmount().compareTo(available) > 0) {
                    throw new BizException("修改后的下拨金额不得超过上级可用结余（可用 " + money(available) + " 元）");
                }
            } else if (nodeLevel == Constants.FUND_LEVEL_DETAIL) {
                // 可用 = 所属申报已下拨 − 同级其他三级下拨
                BigDecimal declareTotal = sumByLevel(approvalId, Constants.FUND_LEVEL_DECLARE, declareId);
                BigDecimal otherDetail = sumByLevel(approvalId, Constants.FUND_LEVEL_DETAIL, declareId).subtract(originalAmount);
                BigDecimal available = declareTotal.subtract(otherDetail);
                if (dto.getAmount().compareTo(available) > 0) {
                    throw new BizException("修改后的下拨金额不得超过所属申报的可用结余（可用 " + money(available) + " 元）");
                }
            }
        }

        // 逐项覆盖（null 表示不修改；空字符串 trim 成 null 再 set 也不触发）
        if (dto.getFundType() != null) {
            fund.setFundType(trimToNull(dto.getFundType()));
        }
        if (dto.getFundSource() != null) {
            fund.setFundSource(trimToNull(dto.getFundSource()));
        }
        if (dto.getAmount() != null) {
            fund.setAmount(dto.getAmount());
        }
        if (dto.getRemark() != null) {
            fund.setRemark(trimToNull(dto.getRemark()));
        }
        if (dto.getOperator() != null) {
            fund.setCreateBy(dto.getOperator().trim());
        }
        if (dto.getOperateTime() != null) {
            fund.setCreateTime(dto.getOperateTime());
        }
        fundMapper.updateById(fund);

        // 附件全量替换：传 null 表示不修改；传空列表或非空列表 = 删除旧附件后重插
        if (dto.getAttachments() != null) {
            fundAttachmentMapper.delete(new LambdaQueryWrapper<ProjectFundAttachment>()
                    .eq(ProjectFundAttachment::getFundId, fund.getId()));
            saveAttachments(fund.getId(), dto.getAttachments());
        }
    }

    /** 批量保存资金凭证附件 */
    private void saveAttachments(Long fundId, List<FundAttachmentDTO> attachments) {
        if (attachments == null || attachments.isEmpty()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        for (FundAttachmentDTO item : attachments) {
            ProjectFundAttachment attachment = new ProjectFundAttachment();
            attachment.setFundId(fundId);
            attachment.setAttachmentType(trimToNull(item.getAttachmentType()));
            attachment.setFileName(item.getFileName().trim());
            attachment.setFileKey(item.getFileKey().trim());
            attachment.setBucket(trimToNull(item.getBucket()));
            attachment.setFileSize(item.getFileSize());
            attachment.setRemark(trimToNull(item.getRemark()));
            attachment.setCreateTime(now);
            fundAttachmentMapper.insert(attachment);
        }
    }

    /** 回填资金拨付记录的凭证附件 */
    private void fillAttachments(List<ProjectFund> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        List<Long> fundIds = records.stream().map(ProjectFund::getId).toList();
        Map<Long, List<ProjectFundAttachment>> attachMap = fundAttachmentMapper.selectList(
                        new LambdaQueryWrapper<ProjectFundAttachment>()
                                .in(ProjectFundAttachment::getFundId, fundIds)
                                .orderByAsc(ProjectFundAttachment::getId))
                .stream()
                .collect(Collectors.groupingBy(ProjectFundAttachment::getFundId));
        records.forEach(record -> record.setAttachments(
                attachMap.getOrDefault(record.getId(), new ArrayList<>())));
    }

    /** 校验申报内容存在且属于当前立项 */
    private ProjectApprovalDeclare requireDeclare(Long declareId, Long approvalId) {
        if (declareId == null) {
            throw new BizException("申报内容ID不能为空");
        }
        ProjectApprovalDeclare declare = declareMapper.selectById(declareId);
        if (declare == null || !approvalId.equals(declare.getApprovalId())) {
            throw new BizException("申报内容不存在或不属于该项目");
        }
        return declare;
    }

    /** 校验申报明细存在且属于当前立项 */
    private ProjectApprovalDetail requireDetail(FundSaveDTO dto, Long approvalId) {
        if (dto.getDetailId() == null) {
            throw new BizException("申报明细ID不能为空");
        }
        ProjectApprovalDetail detail = detailMapper.selectById(dto.getDetailId());
        if (detail == null) {
            throw new BizException("申报明细不存在或已被删除");
        }
        if (dto.getDeclareId() != null && !dto.getDeclareId().equals(detail.getDeclareId())) {
            throw new BizException("申报明细与申报内容不匹配");
        }
        requireDeclare(detail.getDeclareId(), approvalId);
        return detail;
    }

    /** 下拨金额不得超过上级可用结余 */
    private void checkAvailable(BigDecimal available, BigDecimal amount) {
        if (amount.compareTo(available) > 0) {
            throw new BizException("下拨金额不能超过上级可用结余（可用 " + money(available) + " 元）");
        }
    }

    /**
     * 统计资金金额
     * @param declareId 为空时按立项维度统计
     * @note 一级资金登记（nodeLevel=1）仅统计 fundType="拨付" 的记录，"申请"类型不计入可用余额
     */
    private BigDecimal sumByLevel(Long approvalId, int nodeLevel, Long declareId) {
        LambdaQueryWrapper<ProjectFund> wrapper = new LambdaQueryWrapper<ProjectFund>()
                .eq(ProjectFund::getApprovalId, approvalId)
                .eq(ProjectFund::getNodeLevel, nodeLevel);
        // 一级资金登记口径：仅统计 fundType=拨付，排除 fundType=申请
        if (nodeLevel == Constants.FUND_LEVEL_APPROVAL) {
            wrapper.eq(ProjectFund::getFundType, Constants.FUND_TYPE_PAYOUT);
        }
        if (declareId != null) {
            wrapper.eq(ProjectFund::getDeclareId, declareId);
        }
        return fundMapper.selectList(wrapper).stream()
                .map(ProjectFund::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * 组装三级资金树，批量查询避免 N+1
     */
    private List<FundNodeVO> buildTree(List<ProjectApproval> approvals) {
        List<Long> approvalIds = approvals.stream().map(ProjectApproval::getId).toList();

        List<ProjectApprovalDeclare> declares = declareMapper.selectList(
                new LambdaQueryWrapper<ProjectApprovalDeclare>()
                        .in(ProjectApprovalDeclare::getApprovalId, approvalIds)
                        .orderByAsc(ProjectApprovalDeclare::getSort)
                        .orderByAsc(ProjectApprovalDeclare::getId));

        Map<Long, List<ProjectApprovalDetail>> detailMap = new HashMap<>();
        Map<Long, List<ProjectApprovalAttachment>> declareAttachMap = new HashMap<>();
        // 申报单附件：按 declarationId 分组，再反向按 declare.id 挂载到 FundNodeVO.declarationAttachments
        Map<Long, List<FundMaterialAttachmentVO>> declareDeclarationAttachMap = new HashMap<>();
        // 申报内容兜底映射：老立项数据（declareContent 为 null）回查 Declaration 主表的 remark
        // key = ProjectApprovalDeclare.id，value = Declaration.remark
        Map<Long, String> declareRemarkMap = new HashMap<>();
        Set<Long> declarationIds = declares.stream()
                .map(ProjectApprovalDeclare::getDeclarationId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (!declarationIds.isEmpty()) {
            // declarationId → remark 映射，再反向按 declare.id 存入 declareRemarkMap
            // 注意：remark 允许为空，Collectors.toMap 不接受 null 值（会抛 NPE），这里手工装载
            Map<Long, String> declarationIdRemarkMap = new HashMap<>();
            declarationMapper.selectList(
                            new LambdaQueryWrapper<Declaration>()
                                    .in(Declaration::getId, declarationIds)
                                    .select(Declaration::getId, Declaration::getRemark))
                    .forEach(item -> declarationIdRemarkMap.put(item.getId(), item.getRemark()));
            for (ProjectApprovalDeclare dec : declares) {
                if (dec.getDeclarationId() != null) {
                    declareRemarkMap.put(dec.getId(), declarationIdRemarkMap.get(dec.getDeclarationId()));
                }
            }
            // 申报单附件：owner_type=declaration 且 owner_id 命中声明主表 ID；按 ownerId 分组后再反向按 declare.id 挂载
            Map<Long, List<FundMaterialAttachmentVO>> declarationIdAttachMap = new HashMap<>();
            declarationAttachmentMapper.selectList(
                            new LambdaQueryWrapper<DeclarationAttachment>()
                                    .eq(DeclarationAttachment::getOwnerType, "declaration")
                                    .in(DeclarationAttachment::getOwnerId, declarationIds)
                                    .orderByAsc(DeclarationAttachment::getId))
                    .forEach(att -> declarationIdAttachMap
                            .computeIfAbsent(att.getOwnerId(), k -> new ArrayList<>())
                            .add(toMaterial(att)));
            for (ProjectApprovalDeclare dec : declares) {
                if (dec.getDeclarationId() != null) {
                    declareDeclarationAttachMap.put(dec.getId(),
                            declarationIdAttachMap.getOrDefault(dec.getDeclarationId(), Collections.emptyList()));
                }
            }
        }
        // 事项说明兜底映射：老立项数据（remark 为 null）回查申报明细的 remark
        Map<Long, String> householdRemarkMap = new HashMap<>();
        Map<Long, String> facilityRemarkMap = new HashMap<>();
        // 申报明细材料附件：农户取户附件，公共基础设施取设施附件，按关联对象ID分组
        Map<Long, List<FundMaterialAttachmentVO>> materialAttachMap = new HashMap<>();
        // 立项阶段明细附件：与立项管理三级查看一致，取申报附件表中农户/公建明细行上的附件
        Map<String, List<FundMaterialAttachmentVO>> approvalDetailAttachMap = new HashMap<>();
        if (!declares.isEmpty()) {
            List<Long> declareIds = declares.stream().map(ProjectApprovalDeclare::getId).toList();
            List<ProjectApprovalDetail> details = detailMapper.selectList(
                    new LambdaQueryWrapper<ProjectApprovalDetail>()
                            .in(ProjectApprovalDetail::getDeclareId, declareIds)
                            .orderByAsc(ProjectApprovalDetail::getSort)
                            .orderByAsc(ProjectApprovalDetail::getId));
            detailMap = details.stream().collect(Collectors.groupingBy(ProjectApprovalDetail::getDeclareId));
            // 立项阶段明细附件：农户/公建明细对应的申报附件（owner_type=household/public_facility）
            Set<Long> declHouseholdIds = details.stream()
                    .filter(detail -> !isFacilityDetail(detail.getDetailType()))
                    .map(ProjectApprovalDetail::getHouseholdId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            Set<Long> declFacilityIds = details.stream()
                    .filter(detail -> isFacilityDetail(detail.getDetailType()))
                    .map(ProjectApprovalDetail::getFacilityId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            fillApprovalDetailAttachments("household", declHouseholdIds, approvalDetailAttachMap);
            fillApprovalDetailAttachments("public_facility", declFacilityIds, approvalDetailAttachMap);
            // 事项说明兜底：老立项数据（remark 是 null）需要回查申报明细的备注
            if (!declHouseholdIds.isEmpty()) {
                declarationHouseholdMapper.selectList(
                                new LambdaQueryWrapper<DeclarationHousehold>()
                                        .in(DeclarationHousehold::getId, declHouseholdIds)
                                        .select(DeclarationHousehold::getId, DeclarationHousehold::getRemark))
                        .forEach(h -> householdRemarkMap.put(h.getId(), h.getRemark()));
            }
            if (!declFacilityIds.isEmpty()) {
                declarationPublicFacilityMapper.selectList(
                                new LambdaQueryWrapper<DeclarationPublicFacility>()
                                        .in(DeclarationPublicFacility::getId, declFacilityIds)
                                        .select(DeclarationPublicFacility::getId, DeclarationPublicFacility::getRemark))
                        .forEach(f -> facilityRemarkMap.put(f.getId(), f.getRemark()));
            }
            // 农户附件
            List<Long> householdIds = details.stream()
                    .filter(detail -> "HOUSEHOLD".equals(detail.getDetailType()))
                    .map(ProjectApprovalDetail::getTargetId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
            if (!householdIds.isEmpty()) {
                householdAttachmentMapper.selectList(new LambdaQueryWrapper<HouseholdAttachment>()
                                .in(HouseholdAttachment::getHouseholdId, householdIds)
                                .orderByAsc(HouseholdAttachment::getId))
                        .forEach(attachment -> materialAttachMap
                                .computeIfAbsent(attachment.getHouseholdId(), key -> new ArrayList<>())
                                .add(toMaterial(attachment)));
            }
            // 公共基础设施附件
            List<Long> facilityIds = details.stream()
                    .filter(detail -> "FACILITY".equals(detail.getDetailType()))
                    .map(ProjectApprovalDetail::getTargetId)
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
            if (!facilityIds.isEmpty()) {
                facilityAttachmentMapper.selectList(new LambdaQueryWrapper<BaseFacilityAttachment>()
                                .in(BaseFacilityAttachment::getFacilityId, facilityIds)
                                .orderByAsc(BaseFacilityAttachment::getId))
                        .forEach(attachment -> materialAttachMap
                                .computeIfAbsent(attachment.getFacilityId(), key -> new ArrayList<>())
                                .add(toMaterial(attachment)));
            }
            // 申报材料附件（二级页签展示）
            declareAttachMap = approvalAttachmentMapper.selectList(
                            new LambdaQueryWrapper<ProjectApprovalAttachment>()
                                    .in(ProjectApprovalAttachment::getDeclareId, declareIds)
                                    .orderByAsc(ProjectApprovalAttachment::getId))
                    .stream()
                    .filter(item -> item.getDeclareId() != null)
                    .collect(Collectors.groupingBy(ProjectApprovalAttachment::getDeclareId));
        }
        Map<Long, List<ProjectApprovalDeclare>> declareMap = declares.stream()
                .collect(Collectors.groupingBy(ProjectApprovalDeclare::getApprovalId));

        // 立项资料附件（一级项目资金页签展示，declare_id 为空）
        Map<Long, List<ProjectApprovalAttachment>> approvalAttachMap = approvalAttachmentMapper.selectList(
                        new LambdaQueryWrapper<ProjectApprovalAttachment>()
                                .in(ProjectApprovalAttachment::getApprovalId, approvalIds)
                                .isNull(ProjectApprovalAttachment::getDeclareId)
                                .orderByAsc(ProjectApprovalAttachment::getId))
                .stream()
                .collect(Collectors.groupingBy(ProjectApprovalAttachment::getApprovalId));

        // 资金记录按经办时间倒序，首次出现的资金来源即为该节点最新资金来源
        List<ProjectFund> funds = fundMapper.selectList(new LambdaQueryWrapper<ProjectFund>()
                .in(ProjectFund::getApprovalId, approvalIds)
                .orderByDesc(ProjectFund::getCreateTime)
                .orderByDesc(ProjectFund::getId));

        Map<Long, BigDecimal> approvalRegistered = new HashMap<>();
        Map<Long, BigDecimal> approvalAllocated = new HashMap<>();
        Map<Long, String> approvalSource = new HashMap<>();
        Map<Long, BigDecimal> declareAllocated = new HashMap<>();
        Map<Long, String> declareSource = new HashMap<>();
        Map<Long, BigDecimal> detailAllocated = new HashMap<>();
        Map<Long, String> detailSource = new HashMap<>();
        for (ProjectFund fund : funds) {
            BigDecimal amount = fund.getAmount() == null ? BigDecimal.ZERO : fund.getAmount();
            if (fund.getNodeLevel() != null && fund.getNodeLevel() == Constants.FUND_LEVEL_APPROVAL) {
                // 一级资金登记：仅统计 fundType="拨付" 的记录；"申请"类型不计入拨付金额合计与可用余额
                if (Constants.FUND_TYPE_PAYOUT.equals(fund.getFundType())) {
                    approvalRegistered.merge(fund.getApprovalId(), amount, BigDecimal::add);
                }
                approvalSource.putIfAbsent(fund.getApprovalId(), fund.getFundSource());
            } else if (fund.getNodeLevel() != null && fund.getNodeLevel() == Constants.FUND_LEVEL_DECLARE) {
                approvalAllocated.merge(fund.getApprovalId(), amount, BigDecimal::add);
                if (fund.getDeclareId() != null) {
                    declareAllocated.merge(fund.getDeclareId(), amount, BigDecimal::add);
                    declareSource.putIfAbsent(fund.getDeclareId(), fund.getFundSource());
                }
            } else if (fund.getNodeLevel() != null && fund.getNodeLevel() == Constants.FUND_LEVEL_DETAIL) {
                if (fund.getDetailId() != null) {
                    detailAllocated.merge(fund.getDetailId(), amount, BigDecimal::add);
                    detailSource.putIfAbsent(fund.getDetailId(), fund.getFundSource());
                }
            }
        }

        // 二级下拨、三级明细：资金凭证附件
        List<Long> detailFundIds = funds.stream()
                .filter(fund -> fund.getNodeLevel() != null
                        && (fund.getNodeLevel() == Constants.FUND_LEVEL_DECLARE
                        || fund.getNodeLevel() == Constants.FUND_LEVEL_DETAIL))
                .map(ProjectFund::getId)
                .toList();
        Map<Long, List<ProjectFundAttachment>> fundAttachMap = detailFundIds.isEmpty()
                ? Collections.emptyMap()
                : fundAttachmentMapper.selectList(new LambdaQueryWrapper<ProjectFundAttachment>()
                        .in(ProjectFundAttachment::getFundId, detailFundIds)
                        .orderByAsc(ProjectFundAttachment::getId))
                .stream()
                .collect(Collectors.groupingBy(ProjectFundAttachment::getFundId));
        Map<Long, String> detailFundRemark = new HashMap<>();
        Map<Long, List<ProjectFundAttachment>> detailFundAttach = new HashMap<>();
        Map<Long, List<ProjectFundAttachment>> declareFundAttach = new HashMap<>();
        // funds 已按下拨时间倒序，首次出现的非空说明即最近一次拨付说明
        for (ProjectFund fund : funds) {
            if (fund.getNodeLevel() == null || fund.getDeclareId() == null) {
                continue;
            }
            if (fund.getNodeLevel() == Constants.FUND_LEVEL_DECLARE) {
                declareFundAttach.computeIfAbsent(fund.getDeclareId(), key -> new ArrayList<>())
                        .addAll(fundAttachMap.getOrDefault(fund.getId(), Collections.emptyList()));
                continue;
            }
            if (fund.getNodeLevel() != Constants.FUND_LEVEL_DETAIL || fund.getDetailId() == null) {
                continue;
            }
            if (!detailFundRemark.containsKey(fund.getDetailId())
                    && fund.getRemark() != null && !fund.getRemark().isBlank()) {
                detailFundRemark.put(fund.getDetailId(), fund.getRemark());
            }
            detailFundAttach.computeIfAbsent(fund.getDetailId(), key -> new ArrayList<>())
                    .addAll(fundAttachMap.getOrDefault(fund.getId(), Collections.emptyList()));
        }

        List<FundNodeVO> roots = new ArrayList<>(approvals.size());
        for (ProjectApproval approval : approvals) {
            FundNodeVO root = new FundNodeVO();
            root.setId(approval.getId());
            root.setNodeType(Constants.FUND_NODE_APPROVAL);
            root.setCode(approval.getApprovalCode());
            root.setName(approval.getProjectName());
            root.setCategory(approval.getProjectCategory());
            root.setType(approval.getProjectType());
            root.setBudget(approval.getBudget());
            root.setFundSource(approvalSource.get(approval.getId()));
            root.setLeader(approval.getLeader());
            root.setSubmitTime(approval.getSubmitTime());
            root.setStatus(approval.getStatus());
            root.setFundStatus(approval.getFundStatus());
            root.setRemark(approval.getRemark());
            root.setAttachments(approvalAttachMap.getOrDefault(approval.getId(), new ArrayList<>()));
            BigDecimal registered = approvalRegistered.get(approval.getId());
            BigDecimal allocated = approvalAllocated.get(approval.getId());
            root.setAllocatedAmount(registered);
            // 一级结余：上级拨付金额 - 二级下拨金额；未发生拨付时留空，前端展示为 "-"
            root.setBalance(registered == null && allocated == null
                    ? null
                    : nvl(registered).subtract(nvl(allocated)));

            List<FundNodeVO> declareNodes = new ArrayList<>();
            for (ProjectApprovalDeclare declare : declareMap.getOrDefault(approval.getId(), Collections.emptyList())) {
                FundNodeVO declareNode = new FundNodeVO();
                declareNode.setId(declare.getId());
                declareNode.setNodeType(Constants.FUND_NODE_DECLARE);
                declareNode.setCode(declare.getDeclareCode());
                declareNode.setName(declare.getDeclareName());
                declareNode.setCategory(declare.getDeclareCategory());
                declareNode.setType(declare.getDeclareType());
                declareNode.setBudget(declare.getBudget());
                declareNode.setFundSource(declareSource.get(declare.getId()));
                declareNode.setAllocatedAmount(declareAllocated.get(declare.getId()));
                declareNode.setTownName(declare.getTownName());
                declareNode.setVillageName(declare.getVillageName());
                // 申报内容：优先取立项申报节点自身的 declareContent（新立项已写入），为空则回查 Declaration 主表的 remark（老数据兼容）
                String declareContent = declare.getDeclareContent();
                if (declareContent == null || declareContent.isBlank()) {
                    declareContent = declareRemarkMap.get(declare.getId());
                }
                declareNode.setDeclareContent(declareContent);
                declareNode.setDeclarationAttachments(declareDeclarationAttachMap.getOrDefault(declare.getId(), Collections.emptyList()));
                declareNode.setAttachments(declareAttachMap.getOrDefault(declare.getId(), new ArrayList<>()));
                declareNode.setFundAttachments(
                        declareFundAttach.getOrDefault(declare.getId(), new ArrayList<>()));

                List<FundNodeVO> detailNodes = new ArrayList<>();
                for (ProjectApprovalDetail detail : detailMap.getOrDefault(declare.getId(), Collections.emptyList())) {
                    FundNodeVO detailNode = new FundNodeVO();
                    detailNode.setId(detail.getId());
                    detailNode.setNodeType(Constants.FUND_NODE_DETAIL);
                    detailNode.setDetailType(detail.getDetailType());
                    detailNode.setCode(detail.getTargetCode());
                    detailNode.setName(detail.getTargetName());
                    detailNode.setCategory(detail.getDetailType());
                    detailNode.setType(detail.getRegionName());
                    detailNode.setBudget(detail.getAmount());
                    detailNode.setFundSource(detailSource.get(detail.getId()));
                    detailNode.setAllocatedAmount(detailAllocated.get(detail.getId()));
                    // 事项说明：优先取立项明细自身的 remark（新立项已写入），为空则回查申报明细兜底（老数据兼容）
                    String remark = detail.getRemark();
                    if (remark == null || remark.isBlank()) {
                        if (isFacilityDetail(detail.getDetailType()) && detail.getFacilityId() != null) {
                            remark = facilityRemarkMap.get(detail.getFacilityId());
                        } else if (detail.getHouseholdId() != null) {
                            remark = householdRemarkMap.get(detail.getHouseholdId());
                        }
                    }
                    detailNode.setDetailRemark(remark);
                    detailNode.setFundRemark(detailFundRemark.get(detail.getId()));
                    detailNode.setFundAttachments(
                            detailFundAttach.getOrDefault(detail.getId(), new ArrayList<>()));
                    // 立项/申报明细的材料附件：统一取 Declaration 明细表的上传附件
                    // （owner_type=household/public_facility），key 与 approvalDetailAttachMap 相同：ownerType#ownerId
                    boolean facilityDetail = isFacilityDetail(detail.getDetailType());
                    Long ownerId = facilityDetail ? detail.getFacilityId() : detail.getHouseholdId();
                    String ownerType = facilityDetail ? "public_facility" : "household";
                    detailNode.setMaterialAttachments(ownerId == null ? Collections.emptyList()
                            : approvalDetailAttachMap.getOrDefault(ownerType + "#" + ownerId, Collections.emptyList()));
                    // 立项页签附件：与立项管理三级查看一致，展示明细自身的申报材料附件（同源）
                    detailNode.setApprovalAttachments(detailNode.getMaterialAttachments());
                    detailNodes.add(detailNode);
                }
                declareNode.setChildren(detailNodes);
                declareNodes.add(declareNode);
            }
            root.setChildren(declareNodes);
            roots.add(root);
        }
        return roots;
    }

    /** 农户附件转换为统一材料附件VO */
    private FundMaterialAttachmentVO toMaterial(HouseholdAttachment attachment) {
        FundMaterialAttachmentVO vo = new FundMaterialAttachmentVO();
        vo.setId(attachment.getId());
        vo.setAttachmentType(attachment.getAttachmentType());
        vo.setFileName(attachment.getFileName());
        vo.setFileKey(attachment.getFileKey());
        vo.setBucket(attachment.getBucket());
        vo.setFileSize(attachment.getFileSize());
        vo.setRemark(attachment.getRemark());
        vo.setCreateTime(attachment.getCreateTime());
        return vo;
    }

    /** 设施附件转换为统一材料附件VO（设施仅存 filePath，固定使用正式归档桶） */
    private FundMaterialAttachmentVO toMaterial(BaseFacilityAttachment attachment) {
        FundMaterialAttachmentVO vo = new FundMaterialAttachmentVO();
        vo.setId(attachment.getId());
        vo.setAttachmentType(attachment.getAttachmentType());
        vo.setFileName(attachment.getFileName());
        vo.setFileKey(attachment.getFilePath());
        vo.setBucket(Constants.BUCKET_ARCHIVE_FORMAL);
        vo.setFileSize(attachment.getFileSize());
        vo.setRemark(attachment.getRemark());
        vo.setCreateTime(attachment.getCreateTime());
        return vo;
    }

    /** 通用 Declaration 附件转换为统一材料附件VO（字段 1:1 对齐） */
    private FundMaterialAttachmentVO toMaterial(DeclarationAttachment attachment) {
        FundMaterialAttachmentVO vo = new FundMaterialAttachmentVO();
        vo.setId(attachment.getId());
        vo.setAttachmentType(attachment.getAttachmentType());
        vo.setFileName(attachment.getFileName());
        vo.setFileKey(attachment.getFileKey());
        vo.setBucket(attachment.getBucket());
        vo.setFileSize(attachment.getFileSize());
        vo.setRemark(attachment.getRemark());
        vo.setCreateTime(attachment.getCreateTime());
        return vo;
    }

    /** 明细类型是否公建（兼容历史 PUBLIC_FACILITY） */
    private boolean isFacilityDetail(String detailType) {
        return Constants.APPROVAL_DETAIL_TYPE_FACILITY.equals(detailType) || "PUBLIC_FACILITY".equals(detailType);
    }

    /**
     * 批量加载立项阶段明细自身附件，key = ownerType#ownerId。
     * 业务约束：与立项管理三级查看同源，取申报附件表 t_declaration_attachment 中
     * 农户/公建明细行（owner_type=household/public_facility）挂载的附件。
     */
    private void fillApprovalDetailAttachments(String ownerType, Set<Long> ownerIds,
                                               Map<String, List<FundMaterialAttachmentVO>> result) {
        if (ownerIds.isEmpty()) {
            return;
        }
        List<DeclarationAttachment> list = declarationAttachmentMapper.selectList(
                new LambdaQueryWrapper<DeclarationAttachment>()
                        .eq(DeclarationAttachment::getOwnerType, ownerType)
                        .in(DeclarationAttachment::getOwnerId, ownerIds)
                        .orderByAsc(DeclarationAttachment::getId));
        for (DeclarationAttachment item : list) {
            FundMaterialAttachmentVO vo = new FundMaterialAttachmentVO();
            vo.setId(item.getId());
            vo.setAttachmentType(item.getAttachmentType());
            vo.setFileName(item.getFileName());
            vo.setFileKey(item.getFileKey());
            vo.setBucket(item.getBucket());
            vo.setFileSize(item.getFileSize());
            vo.setRemark(item.getRemark());
            vo.setCreateTime(item.getCreateTime());
            result.computeIfAbsent(ownerType + "#" + item.getOwnerId(), k -> new ArrayList<>()).add(vo);
        }
    }

    private BigDecimal nvl(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private String money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private boolean isNotBlank(String value) {
        return value != null && !value.isBlank();
    }

    private String trimToNull(String value) {
        return isNotBlank(value) ? value.trim() : null;
    }

    /**
     * 给 wrapper 追加"立项所属乡镇 region_code = 当前登录人所属乡镇"的数据权限过滤。
     * 未绑定区划 / 解析不到乡镇 → 不过滤（兜底放行）。
     */
    private void applyApprovalRegionScope(LambdaQueryWrapper<ProjectApproval> wrapper) {
        LoginUser loginUser = UserContext.get();
        if (loginUser == null || !isNotBlank(loginUser.getRegionCode())) {
            return;
        }
        // 全部数据权限（系统管理员）：查看全部乡镇数据，不按所属乡镇过滤
        if (loginUser.getDataScope() != null && loginUser.getDataScope() == Constants.DATA_SCOPE_ALL) {
            return;
        }
        String currentCode = loginUser.getRegionCode().trim();
        SysRegion town = null;
        for (int i = 0; i < 6; i++) {
            SysRegion r = regionMapper.selectOne(new LambdaQueryWrapper<SysRegion>()
                    .eq(SysRegion::getCode, currentCode));
            if (r == null) break;
            boolean isTown = ("1".equals(r.getRegionType())
                    || (r.getLevel() != null && r.getLevel() == Constants.REGION_LEVEL_TOWN));
            if (isTown) { town = r; break; }
            if (!isNotBlank(r.getParentCode())) break;
            currentCode = r.getParentCode();
        }
        if (town != null) {
            wrapper.eq(ProjectApproval::getRegionCode, town.getCode());
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void finish(Long approvalId, String finishBy) {
        ProjectApproval approval = approvalMapper.selectById(approvalId);
        if (approval == null) {
            throw new BizException("立项信息不存在或已被删除");
        }
        if (!Constants.APPROVAL_STATUS_APPROVED.equals(approval.getStatus())) {
            throw new BizException("仅审核通过的立项可办结资金台账");
        }
        if (Constants.APPROVAL_FUND_FINISHED.equals(approval.getFundStatus())) {
            throw new BizException("该项目资金台账已办结，请勿重复操作");
        }
        approval.setFundStatus(Constants.APPROVAL_FUND_FINISHED);
        approval.setFundFinishTime(LocalDateTime.now());
        approval.setFundFinishBy(finishBy != null && !finishBy.isBlank() ? finishBy.trim() : null);
        approval.setUpdateTime(LocalDateTime.now());
        approvalMapper.updateById(approval);
    }
}
