package com.msjs.project.service.impl;

import com.msjs.project.common.Constants;
import com.msjs.project.common.LoginUser;
import com.msjs.project.common.UserContext;
import com.msjs.project.entity.SysRegion;
import com.msjs.project.entity.SysDict;
import com.msjs.project.mapper.FundQueryMapper;
import com.msjs.project.mapper.ProjectApprovalMapper;
import com.msjs.project.mapper.SysRegionMapper;
import com.msjs.project.service.ProjectFundQueryService;
import com.msjs.project.service.SysDictService;
import com.msjs.project.vo.FundDetailRowVO;
import com.msjs.project.vo.FundStatVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.OutputStreamWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 资金记录查询 Service
 *
 * <p>和 FundQueryMapper 配套，负责：三段独立查询合并、字典翻译、附件回填、
 * 内存聚合 GlobalSummary、按 groupType 分组出主统计表、内存分页。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectFundQueryServiceImpl implements ProjectFundQueryService {

    private final FundQueryMapper fundQueryMapper;
    private final SysDictService dictService;
    private final SysRegionMapper regionMapper;
    private final ProjectApprovalMapper approvalMapper;

    // ============== 对外接口 ==============

    @Override
    public FundStatVO stat(String year, String regionCode, String groupType, String groupValue) {
        List<FundDetailRowVO> allRaw = collectAll(regionCode, year);
        applyDictLabels(allRaw);

        FundStatVO vo = new FundStatVO();
        // 全局 summary：recordCount 用于右上角 "共 N 条源记录"
        FundStatVO.GlobalSummary gs = new FundStatVO.GlobalSummary();
        gs.setRecordCount(allRaw.size());
        gs.setProjectCount((int) allRaw.stream().map(FundDetailRowVO::getApprovalId).filter(Objects::nonNull).distinct().count());
        gs.setDeclareCount((int) allRaw.stream().map(FundDetailRowVO::getDeclareId).filter(Objects::nonNull).distinct().count());
        vo.setGlobalSummary(gs);

        // "按资金类型" 走专门业务逻辑（不是 fund_type 字段 group by，而是业务概念：
        // 预算/追加申请/批复/拨付/其他/下拨/结余），其 groupValue 是业务 key（budget/apply/...），
        // 不能用原始 fund_type 字段做预过滤，直接交给专门逻辑按业务 key 筛选输出
        List<FundStatVO.Row> rows;
        if ("fundType".equals(groupType)) {
            rows = buildFundTypeSpecificRows(allRaw, groupValue);
        } else {
            // 其他维度：groupValue 预先过滤
            List<FundDetailRowVO> filtered = allRaw;
            if (groupType != null && groupValue != null && !groupValue.isBlank()) {
                filtered = allRaw.stream().filter(r -> {
                    String v = extractGroupValue(r, groupType);
                    return v != null && v.equals(groupValue);
                }).toList();
            }
            rows = buildNestedRows(filtered, groupType, groupValue);
        }
        vo.setRows(rows);
        vo.setTotal((long) rows.size());
        return vo;
    }

    @Override
    public List<FundDetailRowVO> detailList(String year, String regionCode,
                                            String groupType, String groupValue,
                                            String villageName) {
        List<FundDetailRowVO> all = collectAll(regionCode, year);
        applyDictLabels(all);
        attachAttachCount(all);

        // 1) 大分组过滤
        if (groupType != null && groupValue != null && !groupValue.isBlank()) {
            all = all.stream().filter(row -> matchGroup(row, groupType, groupValue))
                    .collect(Collectors.toList());
        }
        // 2) 村组过滤（选填，精确到某村的流水）
        String vn = blankToNull(villageName);
        if (vn != null) {
            String finalVn = vn;
            all = all.stream().filter(row -> {
                String rv = blankToNull(row.getVillageName()) == null ? "(未填)" : row.getVillageName();
                return finalVn.equals(rv);
            }).collect(Collectors.toList());
        }
        return all;
    }

    // ============== 内部 ==============

    /** 三段独立查询合并，按 createTime DESC + id DESC 排序 */
    private List<FundDetailRowVO> collectAll(String regionCode, String year) {
        FundQueryMapper.QueryParams p = buildQueryParams(regionCode, year);
        List<FundDetailRowVO> all = new ArrayList<>();
        all.addAll(fundQueryMapper.selectLevel1(p));
        all.addAll(fundQueryMapper.selectLevel2(p));
        all.addAll(fundQueryMapper.selectLevel3(p));

        // 合并后排序
        all.sort((a, b) -> {
            LocalDateTime ta = a.getCreateTime(), tb = b.getCreateTime();
            int c = (ta == null ? LocalDateTime.MIN : ta).compareTo(tb == null ? LocalDateTime.MIN : tb);
            if (c != 0) return -c;
            return Long.compare(b.getId() == null ? 0 : b.getId(), a.getId() == null ? 0 : a.getId());
        });
        return all;
    }

    private FundQueryMapper.QueryParams buildQueryParams(String regionCode, String year) {
        FundQueryMapper.QueryParams p = new FundQueryMapper.QueryParams();
        p.setYear(blankToNull(year));
        // 数据权限：当前登录用户能看到的全部区划
        List<String> scopeCodes = collectUserScopeRegionCodes();
        // 前端可选传入的筛选区划（包含其后代）
        List<String> requestCodes = collectDescendantRegionCodes(regionCode);

        List<String> finalCodes;
        if (scopeCodes == null) {
            // scopeCodes == null 表示 DATA_SCOPE_ALL，全量放行；requestCodes 为空表示不限区划，交给 SQL 跳过过滤
            finalCodes = requestCodes;
        } else if (scopeCodes.isEmpty()) {
            // 用户未绑定区划，返回不可能匹配的编码，保证查不到数据
            finalCodes = List.of(Constants.DATA_SCOPE_NO_MATCH_CODE);
        } else if (requestCodes == null || requestCodes.isEmpty()) {
            finalCodes = scopeCodes;
        } else {
            Set<String> scopeSet = new HashSet<>(scopeCodes);
            finalCodes = requestCodes.stream().filter(scopeSet::contains).toList();
            // 区划求交为空 → 没有权限可看，用占位码让 IN 匹配 0 行
            if (finalCodes.isEmpty()) {
                finalCodes = List.of(Constants.DATA_SCOPE_NO_MATCH_CODE);
            }
        }
        p.setRegionCodes(finalCodes);
        return p;
    }

    /**
     * 根据当前登录用户的数据权限范围，计算其有权访问的全部区划 code。
     * 返回 null 表示 DATA_SCOPE_ALL（全部数据权限，不做过滤）。
     */
    private List<String> collectUserScopeRegionCodes() {
        LoginUser user = UserContext.get();
        if (user == null || user.getDataScope() == null) {
            return List.of(Constants.DATA_SCOPE_NO_MATCH_CODE);
        }
        if (user.getDataScope() == Constants.DATA_SCOPE_ALL) {
            return null;
        }
        String userCode = user.getRegionCode();
        if (userCode == null || userCode.isBlank()) {
            return List.of(Constants.DATA_SCOPE_NO_MATCH_CODE);
        }
        if (user.getDataScope() == Constants.DATA_SCOPE_REGION_ONLY) {
            return List.of(userCode.trim());
        }
        return collectDescendantRegionCodes(userCode);
    }

    /** 递归收集本级区划 + 全部后代区划 code */
    private List<String> collectDescendantRegionCodes(String regionCode) {
        if (regionCode == null || regionCode.isBlank()) return Collections.emptyList();
        List<SysRegion> all = regionMapper.selectList(null);
        Set<String> targets = new HashSet<>();
        collectChildren(all, regionCode.trim(), targets);
        return new ArrayList<>(targets);
    }

    private void collectChildren(List<SysRegion> all, String parent, Set<String> out) {
        // SysRegion.code / parentCode 字段
        out.add(parent);
        for (SysRegion r : all) {
            if (parent.equals(r.getParentCode())) {
                collectChildren(all, r.getCode(), out);
            }
        }
    }

    /** 字典一次性构建 */
    private static final String[] DICT_TYPES = {
            "zi_jin_lei_xing",  // nodeLevel=1 资金类型
            "xia_bo_lei_xing",  // nodeLevel=2/3 下拨类型
            "zi_jin_lai_yuan",  // 资金来源
            "xiang_mu_lei_bie", // 项目类别
            "xiang_mu_lei_xing" // 项目类型
    };

    private Map<String, Map<String, String>> buildDictCache() {
        Map<String, Map<String, String>> cache = new HashMap<>();
        for (String type : DICT_TYPES) {
            List<SysDict> dicts = dictService.listByType(type);
            Map<String, String> inner = new HashMap<>();
            if (dicts != null) {
                for (SysDict d : dicts) {
                    if (d.getDictValue() != null) {
                        inner.put(d.getDictValue(), d.getDictLabel());
                    }
                }
            }
            cache.put(type, inner);
        }
        return cache;
    }

    private void applyDictLabels(List<FundDetailRowVO> rows) {
        if (rows == null || rows.isEmpty()) return;
        Map<String, Map<String, String>> cache = buildDictCache();
        Map<String, String> zjlx   = cache.getOrDefault("zi_jin_lei_xing",   Collections.emptyMap());
        Map<String, String> xblx   = cache.getOrDefault("xia_bo_lei_xing",   Collections.emptyMap());
        Map<String, String> zjly   = cache.getOrDefault("zi_jin_lai_yuan",   Collections.emptyMap());
        Map<String, String> xmlb   = cache.getOrDefault("xiang_mu_lei_bie",  Collections.emptyMap());
        Map<String, String> xmlx   = cache.getOrDefault("xiang_mu_lei_xing", Collections.emptyMap());

        for (FundDetailRowVO row : rows) {
            // 节点层级
            if (row.getNodeLevel() != null) {
                switch (row.getNodeLevel()) {
                    case 1 -> row.setNodeLevelLabel("项目级拨付资金统计");
                    case 2 -> row.setNodeLevelLabel("申报单下拨资金");
                    case 3 -> row.setNodeLevelLabel("到户/公建下拨资金");
                    default -> row.setNodeLevelLabel("未知");
                }
            }
            // 资金类型：1级用 zi_jin_lei_xing，2/3 级用 xia_bo_lei_xing
            Map<String, String> fundTypeDict = row.getNodeLevel() != null && row.getNodeLevel() == 1 ? zjlx : xblx;
            row.setFundTypeLabel(blankToLabel(row.getFundType(), fundTypeDict));
            // 资金来源 / 项目类别 / 项目类型
            row.setFundSourceLabel(blankToLabel(row.getFundSource(), zjly));
            row.setProjectCategoryLabel(blankToLabel(row.getProjectCategory(), xmlb));
            row.setProjectTypeLabel(blankToLabel(row.getProjectType(), xmlx));
        }
    }

    /** 批量回填附件数量 */
    private void attachAttachCount(List<FundDetailRowVO> rows) {
        if (rows == null || rows.isEmpty()) return;
        List<Long> ids = rows.stream().map(FundDetailRowVO::getId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        if (ids.isEmpty()) return;
        List<Map<String, Object>> counts = fundQueryMapper.selectAttachCount(ids);
        Map<Long, Integer> map = new HashMap<>();
        if (counts != null) {
            for (Map<String, Object> m : counts) {
                Object fid = m.get("fundId");
                Object cnt = m.get("cnt");
                if (fid != null) {
                    long id = ((Number) fid).longValue();
                    int c = cnt == null ? 0 : ((Number) cnt).intValue();
                    map.put(id, c);
                }
            }
        }
        for (FundDetailRowVO row : rows) {
            row.setAttachCount(map.getOrDefault(row.getId(), 0));
        }
    }

    // ============== 聚合 ==============

    // ============== 特殊：按资金类型（业务口径 5 类，非 fund_type 字段 group by） ==============

    /**
     * "按资金类型" 分组维度的专门业务逻辑。
     *
     * <p>固定输出 5 行大分组，每行内部再按 village 子分桶：</p>
     * <ol>
     *   <li>预算（项目预算）= 立项项目 t_project_approval.budget 之和</li>
     *   <li>追加申请 = nodeLevel=1 AND fund_type='1'（字典"申请"）</li>
     *   <li>拨付     = nodeLevel=1 AND (fund_type='2' OR fund_type IS NULL)（字典"拨付" + 未填归入）</li>
     *   <li>下拨     = nodeLevel=2（二级下拨，不含三级到户/公建明细下拨）</li>
     *   <li>结余     = 拨付合计 - 下拨合计（计算项）</li>
     * </ol>
     * 最后追加 grandTotal 总计行。
     *
     * @param groupValue 左侧单选某一资金类型时的业务 key（budget/apply/approve/pay/other/allocate/balance）；
     *                   为空时输出全部类型，非空时只输出所选类型行
     */
    private List<FundStatVO.Row> buildFundTypeSpecificRows(List<FundDetailRowVO> all, String groupValue) {
        List<FundStatVO.Row> out = new ArrayList<>();

        // fund_type=2 或 null（拨付）, fund_type='批复'字典值, fund_type='其他'字典值
        // 动态取 zi_jin_lei_xing 字典，除 1(追加申请)/2(拨付) 外，其余按 label 归批复 / 其他
        Set<String> fundTypeDictValues = new HashSet<>();
        Map<String, String> fundTypeDictLabels = new HashMap<>();
        List<SysDict> dictItems = dictService.listByType("zi_jin_lei_xing");
        if (dictItems != null) {
            for (SysDict d : dictItems) {
                if (d.getDictValue() != null) {
                    fundTypeDictValues.add(d.getDictValue());
                    fundTypeDictLabels.put(d.getDictValue(), d.getDictLabel() != null ? d.getDictLabel() : d.getDictValue());
                }
            }
        }

        // 分桶
        List<FundDetailRowVO> applyRows = all.stream()
                .filter(r -> r.getNodeLevel() != null && r.getNodeLevel() == 1 && "1".equals(r.getFundType())).toList();
        List<FundDetailRowVO> payRows = all.stream()
                .filter(r -> r.getNodeLevel() != null && r.getNodeLevel() == 1
                        && ("2".equals(r.getFundType()) || r.getFundType() == null)).toList();
        List<FundDetailRowVO> allocateRows = all.stream()
                .filter(r -> r.getNodeLevel() != null && r.getNodeLevel() == 2).toList();
        // 批复组：nodeLevel=1 且 fund_type 字典 label 含"批复"
        List<FundDetailRowVO> approveRows = all.stream()
                .filter(r -> {
                    if (r.getNodeLevel() == null || r.getNodeLevel() != 1) return false;
                    String ft = r.getFundType();
                    if (ft == null || "1".equals(ft) || "2".equals(ft)) return false;
                    String lb = fundTypeDictLabels.getOrDefault(ft, "");
                    return lb.contains("批复");
                }).toList();
        // 其他组：nodeLevel=1 且 fund_type 字典剩余项（label 不含"批复"）
        List<FundDetailRowVO> otherRows = all.stream()
                .filter(r -> {
                    if (r.getNodeLevel() == null || r.getNodeLevel() != 1) return false;
                    String ft = r.getFundType();
                    if (ft == null || "1".equals(ft) || "2".equals(ft)) return false;
                    String lb = fundTypeDictLabels.getOrDefault(ft, "");
                    return !lb.contains("批复");
                }).toList();

        // ---- ① 预算 ----
        Set<Long> approvalIds = all.stream().map(FundDetailRowVO::getApprovalId)
                .filter(Objects::nonNull).collect(Collectors.toCollection(LinkedHashSet::new));
        BigDecimal totalBudget = approvalIds.isEmpty() ? BigDecimal.ZERO : approvalMapper.selectBudgetSumByIds(approvalIds);
        out.add(buildOneRow("budget", "预算", "全部村组", Collections.emptyList(), true, false, null));
        out.get(out.size() - 1).setAmount(totalBudget == null ? BigDecimal.ZERO : totalBudget);

        // ---- ② 追加申请 ----
        out.add(buildOneRow("apply", "追加申请", "全部村组", applyRows, true, false, null));

        // ---- ③ 批复 ----
        out.add(buildOneRow("approve", "批复", "全部村组", approveRows, true, false, null));

        // ---- ④ 拨付 ----
        out.add(buildOneRow("pay", "拨付", "全部村组", payRows, true, false, null));

        // ---- ⑤ 其他 ----
        out.add(buildOneRow("other", "其他", "全部村组", otherRows, true, false, null));

        // ---- ⑥ 下拨 ----
        out.add(buildOneRow("allocate", "下拨", "全部村组", allocateRows, true, false, null));

        // ---- ⑦ 结余（计算项） ----
        BigDecimal payAmt = sumAmount(payRows);
        BigDecimal allocAmt = sumAmount(allocateRows);
        BigDecimal totalBalance = payAmt.subtract(allocAmt);
        FundStatVO.Row balanceRow = buildSimpleAmountRow("balance", "拨付结余", "全部村组", totalBalance, true);
        out.add(balanceRow);

        // 左侧单选某一资金类型时，右侧只输出所选类型这一行（而不是把全部类型平铺出来，其余类型显示 0）
        String selected = blankToNull(groupValue);
        if (selected != null) {
            List<FundStatVO.Row> matched = out.stream()
                    .filter(r -> selected.equals(r.getGroupValue()))
                    .collect(Collectors.toList());
            if (!matched.isEmpty()) return matched;
        }
        return out;
    }

    /**
     * 把 totalBudget 按 fund 明细中各 village 的 fund 金额占比 分摊
     * （预算是 approval 层面的概念，没有直接 village 字段；同一项目的 fund 记录 village 分布视为预算的 village 分布）
     */
    private Map<String, BigDecimal> splitBudgetByVillage(List<FundDetailRowVO> all, BigDecimal totalBudget) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        if (totalBudget == null || totalBudget.compareTo(BigDecimal.ZERO) == 0 || all.isEmpty()) {
            return out;
        }
        // 先按 village 聚合 fund 金额（任何 nodeLevel 都算，作为权重）
        Map<String, BigDecimal> weightByVillage = new LinkedHashMap<>();
        BigDecimal totalWeight = BigDecimal.ZERO;
        for (FundDetailRowVO r : all) {
            String v = blankToNull(r.getVillageName()) == null ? "(未填)" : r.getVillageName();
            BigDecimal amt = r.getAmount() == null ? BigDecimal.ZERO : r.getAmount();
            weightByVillage.merge(v, amt, BigDecimal::add);
            totalWeight = totalWeight.add(amt);
        }
        if (totalWeight.compareTo(BigDecimal.ZERO) == 0) {
            return out;
        }
        for (Map.Entry<String, BigDecimal> e : weightByVillage.entrySet()) {
            BigDecimal ratio = e.getValue().divide(totalWeight, 6, java.math.RoundingMode.HALF_UP);
            out.put(e.getKey(), totalBudget.multiply(ratio).setScale(2, java.math.RoundingMode.HALF_UP));
        }
        return out;
    }

    /** 把一个 fund 明细集合按 village 拆成「summary 行 + village 子层」两层嵌套 Row 列表 */
    private List<FundStatVO.Row> buildSingleGroupWithVillage(String groupValue, String groupLabel,
                                                            List<FundDetailRowVO> rows) {
        List<FundStatVO.Row> out = new ArrayList<>();
        // summary 行（全部村组）
        out.add(buildOneRow(groupValue, groupLabel, "全部村组", rows, true, false, null));
        // village 明细行：按字典全量输出（无数据也出一行 0 值）
        Map<String, List<FundDetailRowVO>> villageBucket = rows.stream()
                .collect(Collectors.groupingBy(
                        r -> blankToNull(r.getVillageName()) == null ? "(未填)" : r.getVillageName(),
                        HashMap::new, Collectors.toList()));
        for (String v : getAllVillageNames()) {
            List<FundDetailRowVO> vRows = villageBucket.getOrDefault(v, Collections.emptyList());
            out.add(buildOneRow(groupValue, groupLabel, v, vRows, false, false, null));
        }
        return out;
    }

    /** 构造一个只有金额、没有 fund 明细行的轻量 Row（用于预算/结余这两个计算项） */
    private FundStatVO.Row buildSimpleAmountRow(String groupValue, String groupLabel, String villageName,
                                                BigDecimal amount, boolean groupSummary) {
        FundStatVO.Row r = new FundStatVO.Row();
        r.setGroupValue(groupValue);
        r.setGroupLabel(groupLabel);
        r.setVillageName(villageName);
        r.setGroupSummary(groupSummary);
        r.setGrandTotal(false);
        r.setAmount(amount == null ? BigDecimal.ZERO : amount);
        r.setRecordCount(0);
        r.setProjectCount(0);
        r.setVillageCoverage(0);
        return r;
    }

    private List<FundDetailRowVO> filterByVillage(List<FundDetailRowVO> rows, String village) {
        if (village == null) return rows;
        return rows.stream().filter(r -> {
            String vn = blankToNull(r.getVillageName()) == null ? "(未填)" : r.getVillageName();
            return village.equals(vn);
        }).toList();
    }

    private int computeProjectsByVillage(List<FundDetailRowVO> all, String village) {
        Set<Long> projs = new HashSet<>();
        for (FundDetailRowVO r : all) {
            String vn = blankToNull(r.getVillageName()) == null ? "(未填)" : r.getVillageName();
            if (village.equals(vn) && r.getApprovalId() != null) {
                projs.add(r.getApprovalId());
            }
        }
        return projs.size();
    }

    // ============== 嵌套聚合（仿照 DeclarationQuery 后端模式） ==============

    /** 村全量字典缓存（level=5 即村，name 作 join key）——按字典全量 left join，无数据也输出 */
    private volatile List<String> allVillageNamesCache;
    private List<String> getAllVillageNames() {
        if (allVillageNamesCache != null) return allVillageNamesCache;
        synchronized (this) {
            if (allVillageNamesCache != null) return allVillageNamesCache;
            List<SysRegion> levels = regionMapper.selectList(
                    new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<SysRegion>()
                            .eq(SysRegion::getLevel, 5)
                            .orderByAsc(SysRegion::getSort));
            List<String> names = new ArrayList<>();
            for (SysRegion r : levels) if (r.getName() != null && !r.getName().isBlank()) names.add(r.getName());
            allVillageNamesCache = names;
            return names;
        }
    }

    /**
     * 构造两层嵌套 rows：大分组（按 groupType）→ 每个大分组下按 village 子分组
     * 每个大分组先输出一行 groupSummary=true 的 "全部村组" 汇总行，再依次输出该大分组下的具体村组明细行。
     * 最后追加一行 grandTotal=true 的总计行（remark="全部区划"）。
     *
     * <p>特例：groupType=village 时，大分组就是村组本身，按字典全量村组顺序输出（无数据也出一行 0 值）。</p>
     * <p>二级村组：按字典全量输出（无数据也出一行 0 值），left join 当前大分组下的实际数据。</p>
     */
    private List<FundStatVO.Row> buildNestedRows(List<FundDetailRowVO> all, String groupType, String selectedValue) {
        String gt = (groupType == null || groupType.isBlank()) ? "fundType" : groupType;
        boolean isVillageGroup = "village".equals(gt);
        // 需要按字典全量输出的分组维度（无数据也出一行 0 值）
        boolean dictAllMode = isVillageGroup || "fundSource".equals(gt) || "nodeLevel".equals(gt);

        // ==== 村字典全量（level=5） ====
        List<String> allVillageNames = getAllVillageNames();

        // ==== 先把 all 按 villageName 建索引（给外层 village group 和二级村组用） ====
        Map<String, List<FundDetailRowVO>> allByVillage = new HashMap<>();
        for (FundDetailRowVO row : all) {
            String vn = blankToNull(row.getVillageName()) == null ? "(未填)" : row.getVillageName();
            allByVillage.computeIfAbsent(vn, k -> new ArrayList<>()).add(row);
        }

        // 1) 大分组：先按 gt 分桶
        Map<String, List<FundDetailRowVO>> grouped = new LinkedHashMap<>();
        Map<String, String> labels = new HashMap<>();
        for (FundDetailRowVO row : all) {
            // fundSource 维度只统计拨付（nodeLevel=1 的 fundType='2' 或 null），排除追加申请（fundType='1'）
            // 下拨（nodeLevel=2/3）也纳入统计，因为资金来源在各层级都有意义
            if ("fundSource".equals(gt)) {
                if (row.getNodeLevel() != null && row.getNodeLevel() == 1
                        && "1".equals(row.getFundType())) {
                    continue; // 跳过追加申请
                }
            }
            // nodeLevel 维度：nodeLevel=1 只算拨付（fundType='2' 或 null），排除追加申请/批复/其他
            // nodeLevel=2/3 全量纳入（下拨没有资金类型细分）
            if ("nodeLevel".equals(gt) && row.getNodeLevel() != null && row.getNodeLevel() == 1) {
                String ft = row.getFundType();
                if (!"2".equals(ft) && ft != null) {
                    continue;
                }
            }
            String val = extractGroupValue(row, gt);
            if (val == null) continue;
            labels.put(val, extractGroupLabel(row, gt));
            grouped.computeIfAbsent(val, k -> new ArrayList<>()).add(row);
        }

        List<FundStatVO.Row> out = new ArrayList<>();

        // 排序：nodeLevel 固定按 1→2→3 顺序；fundSource 按字典全量顺序；village 按字典全量顺序；其余按总金额降序
        List<Map.Entry<String, List<FundDetailRowVO>>> sortedGroups;
        if (isVillageGroup) {
            // village 分组：外层按字典全量顺序（name 匹配 grouped key）
            sortedGroups = new ArrayList<>();
            for (String vName : allVillageNames) {
                List<FundDetailRowVO> vRows = allByVillage.getOrDefault(vName, Collections.emptyList());
                if (vRows.isEmpty() && !grouped.containsKey(vName)) {
                    sortedGroups.add(new java.util.AbstractMap.SimpleEntry<>(vName, Collections.emptyList()));
                    labels.put(vName, vName);
                } else if (grouped.containsKey(vName)) {
                    sortedGroups.add(new java.util.AbstractMap.SimpleEntry<>(vName, grouped.get(vName)));
                }
            }
        } else if ("nodeLevel".equals(gt)) {
            // nodeLevel：固定 3 个层级，全量输出（字典里没数据也出 0 值）
            sortedGroups = new ArrayList<>();
            String[][] fixed = {
                    {"1", "项目级拨付资金统计"},
                    {"2", "申报单下拨资金"},
                    {"3", "到户/公建下拨资金"}
            };
            for (String[] item : fixed) {
                String val = item[0];
                String lb  = item[1];
                List<FundDetailRowVO> bucket = grouped.getOrDefault(val, Collections.emptyList());
                labels.put(val, lb);
                sortedGroups.add(new java.util.AbstractMap.SimpleEntry<>(val, bucket));
            }
        } else if ("fundSource".equals(gt)) {
            // fundSource：按字典全量输出（zi_jin_lai_yuan），无数据也出 0 值
            sortedGroups = new ArrayList<>();
            List<SysDict> dictItems = dictService.listByType("zi_jin_lai_yuan");
            if (dictItems != null) {
                for (SysDict d : dictItems) {
                    String val = d.getDictValue();
                    if (val == null) continue;
                    List<FundDetailRowVO> bucket = grouped.getOrDefault(val, Collections.emptyList());
                    labels.put(val, d.getDictLabel() != null ? d.getDictLabel() : val);
                    sortedGroups.add(new java.util.AbstractMap.SimpleEntry<>(val, bucket));
                }
            }
            // 再补上数据里有但字典里没的（脏数据兜底）
            for (Map.Entry<String, List<FundDetailRowVO>> e : grouped.entrySet()) {
                boolean already = sortedGroups.stream().anyMatch(s -> s.getKey().equals(e.getKey()));
                if (!already) {
                    labels.putIfAbsent(e.getKey(), e.getKey());
                    sortedGroups.add(e);
                }
            }
        } else {
            sortedGroups = new ArrayList<>(grouped.entrySet());
            sortedGroups.sort((a, b) -> {
                BigDecimal sa = sumAmount(a.getValue()), sb = sumAmount(b.getValue());
                return sb.compareTo(sa);
            });
        }

        // 左侧单选某一项（资金来源 / 节点层级）时，右侧只输出所选分组，
        // 不再把该维度的全部分组平铺出来（避免其他分组显示 0）
        String selected = blankToNull(selectedValue);
        if (selected != null) {
            List<Map.Entry<String, List<FundDetailRowVO>>> only = new ArrayList<>();
            for (Map.Entry<String, List<FundDetailRowVO>> e : sortedGroups) {
                if (selected.equals(e.getKey())) {
                    only.add(e);
                    break;
                }
            }
            if (only.isEmpty()) {
                // 字典里没有该值（脏数据兜底）：仍按所选值输出一行 0 值
                labels.putIfAbsent(selected, selected);
                only.add(new java.util.AbstractMap.SimpleEntry<>(
                        selected, grouped.getOrDefault(selected, Collections.emptyList())));
            }
            sortedGroups = only;
        }

        // 2) 遍历每个大分组：扁平输出 groupSummary 行（全部村组）
        //    例外：village 本身就是最末级
        boolean needVillageNest = isVillageGroup;
        for (Map.Entry<String, List<FundDetailRowVO>> e : sortedGroups) {
            String bigGroupValue = e.getKey();
            String bigGroupLabel = labels.getOrDefault(bigGroupValue, bigGroupValue);
            List<FundDetailRowVO> bucket = e.getValue();

            // 2a) 大分组整体汇总行
            out.add(buildOneRow(bigGroupValue, bigGroupLabel, "全部村组", bucket,
                    true, false, null));

            if (needVillageNest && !isVillageGroup) {
                // 2b) 该大分组下按字典全量村组输出明细行（无数据也出一行 0 值）
                Map<String, List<FundDetailRowVO>> bucketByVillage = new HashMap<>();
                for (FundDetailRowVO r : bucket) {
                    String vn = blankToNull(r.getVillageName()) == null ? "(未填)" : r.getVillageName();
                    bucketByVillage.computeIfAbsent(vn, k -> new ArrayList<>()).add(r);
                }
                for (String vName : allVillageNames) {
                    List<FundDetailRowVO> vRows = bucketByVillage.getOrDefault(vName, Collections.emptyList());
                    out.add(buildOneRow(bigGroupValue, bigGroupLabel, vName, vRows,
                            false, false, null));
                }
            }
        }

        return out;
    }

    /** 按给定明细行集合聚合出一行 Row */
    private FundStatVO.Row buildOneRow(String groupValue, String groupLabel, String villageName,
                                       List<FundDetailRowVO> rows,
                                       boolean groupSummary, boolean grandTotal, String remark) {
        FundStatVO.Row r = new FundStatVO.Row();
        r.setGroupValue(groupValue);
        r.setGroupLabel(groupLabel);
        r.setVillageName(villageName);
        r.setGroupSummary(groupSummary);
        r.setGrandTotal(grandTotal);
        r.setRemark(remark);
        r.setRecordCount(rows.size());

        Set<Long> projs = new HashSet<>();
        Set<String> villages = new HashSet<>();
        BigDecimal amt = BigDecimal.ZERO;
        for (FundDetailRowVO row : rows) {
            if (row.getApprovalId() != null) projs.add(row.getApprovalId());
            String vn = blankToNull(row.getVillageName());
            if (vn != null) villages.add(vn);
            BigDecimal a = row.getAmount() == null ? BigDecimal.ZERO : row.getAmount();
            amt = amt.add(a);
        }
        r.setProjectCount(projs.size());
        r.setVillageCoverage(villages.size());
        r.setAmount(amt);
        return r;
    }

    private String extractGroupValue(FundDetailRowVO r, String gt) {
        if (gt == null) gt = "fundType";
        return switch (gt) {
            case "fundSource" -> blankToNull(r.getFundSource());
            case "nodeLevel"  -> r.getNodeLevel() == null ? null : String.valueOf(r.getNodeLevel());
            case "village"    -> blankToNull(r.getVillageName());
            default -> blankToNull(r.getFundType());
        };
    }

    private String extractGroupLabel(FundDetailRowVO r, String gt) {
        if (gt == null) gt = "fundType";
        return switch (gt) {
            case "fundSource" -> r.getFundSourceLabel() != null ? r.getFundSourceLabel() : blankToNull(r.getFundSource());
            case "nodeLevel"  -> r.getNodeLevelLabel() != null ? r.getNodeLevelLabel() : (r.getNodeLevel() == null ? null : String.valueOf(r.getNodeLevel()));
            case "village"    -> blankToNull(r.getVillageName());
            default -> r.getFundTypeLabel() != null ? r.getFundTypeLabel() : blankToNull(r.getFundType());
        };
    }

    /** detailList 接口里，根据 groupType + groupValue 把明细行过滤出来 */
    private boolean matchGroup(FundDetailRowVO row, String gt, String gv) {
        String val = extractGroupValue(row, gt);
        if (val == null) return false;
        return val.equals(gv);
    }

    // ============== 导出（CSV 格式，和 DeclarationQuery 保持一致） ==============

    /**
     * 导出当前分组下的全部明细到 CSV（UTF-8 BOM，Excel 直接打开不乱码）。
     *
     * @return 文件字节流，Controller 写入 ResponseOutputStream
     */
    @Override
    public byte[] exportCsv(String year, String regionCode,
                            String groupType, String groupValue,
                            String villageName) {
        List<FundDetailRowVO> rows = detailList(year, regionCode, groupType, groupValue, villageName);
        if (rows.size() > 5000) {
            throw new RuntimeException("导出上限 5000 条，请缩小筛选范围");
        }

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (OutputStreamWriter w = new OutputStreamWriter(baos, StandardCharsets.UTF_8)) {
            w.write('\ufeff'); // BOM
            // 表头（和文档一致）
            w.write("节点层级,立项编号,项目名称,申报编号,申报名称,明细名称,资金类型,资金来源,金额,乡镇,村组,经办人,经办时间,备注\n");
            for (FundDetailRowVO r : rows) {
                w.write(csv(r.getNodeLevelLabel())); w.write(',');
                w.write(csv(r.getApprovalCode()));  w.write(',');
                w.write(csv(r.getProjectName()));   w.write(',');
                w.write(csv(r.getDeclareCode()));   w.write(',');
                w.write(csv(r.getDeclareName()));   w.write(',');
                w.write(csv(r.getDetailName()));    w.write(',');
                w.write(csv(r.getFundTypeLabel())); w.write(',');
                w.write(csv(r.getFundSourceLabel()));w.write(',');
                w.write(csv(r.getAmount() == null ? null : r.getAmount().toPlainString())); w.write(',');
                w.write(csv(r.getTownName()));      w.write(',');
                w.write(csv(r.getVillageName()));   w.write(',');
                w.write(csv(r.getCreateBy()));      w.write(',');
                w.write(csv(r.getCreateTime() == null ? null : r.getCreateTime().toString())); w.write(',');
                w.write(csv(r.getRemark()));        w.write('\n');
            }
            // 尾部统计口径小字
            w.write("\n统计口径：登记合计为 nodeLevel=1 金额，下拨合计仅统计 nodeLevel=2 二级下拨（不含三级到户/公建明细下拨）。\n");
        } catch (Exception e) {
            log.error("导出 CSV 失败", e);
            throw new RuntimeException("导出失败：" + e.getMessage());
        }
        return baos.toByteArray();
    }

    private static String csv(String s) {
        if (s == null) return "";
        String x = s.replace("\"", "\"\"");
        return x.contains(",") || x.contains("\n") || x.contains("\"") ? "\"" + x + "\"" : x;
    }

    // ============== 工具 ==============

    private static String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }

    private static String blankToLabel(String value, Map<String, String> dict) {
        if (value == null) return "";
        if (dict == null || dict.isEmpty()) return value;
        String v = dict.get(value);
        return v == null ? value : v;
    }

    private static int parseIntOr(String s, int fallback) {
        try { return Integer.parseInt(s); } catch (Exception e) { return fallback; }
    }

    private static BigDecimal sumAmount(List<FundDetailRowVO> rows) {
        BigDecimal r = BigDecimal.ZERO;
        for (FundDetailRowVO row : rows) {
            BigDecimal a = row.getAmount() == null ? BigDecimal.ZERO : row.getAmount();
            r = r.add(a);
        }
        return r;
    }
}
