package com.msjs.project.mapper;

import com.msjs.project.vo.ProjectCycleRawVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/**
 * 项目全周期查询 Mapper
 *
 * <p>以 declare（申报单）为查询粒度，关联 approval、detail、fund 表。
 *    Service 层基于原始行做：字典翻译、项目状态计算、5套方案的分组聚合。</p>
 */
@Mapper
public interface ProjectCycleQueryMapper {

    /**
     * 查询全部原始明细行（以 declare 为粒度）
     */
    @Select("<script>" +
            " SELECT " +
            "   a.id AS approvalId, " +
            "   a.approval_code AS approvalCode, " +
            "   a.project_name AS projectName, " +
            "   a.project_source AS projectSource, " +
            "   a.project_category AS projectCategory, " +
            "   a.project_type AS projectType, " +
            "   a.status AS approvalStatus, " +
            "   a.accept_status AS acceptStatus, " +
            "   a.budget AS budget, " +
            "   a.region_code AS regionCode, " +
            "   a.submit_time AS submitTime, " +
            "   ar.create_time AS archiveCreateTime, " +
            "   d.id AS declareId, " +
            "   d.declare_category AS declareCategory, " +
            "   d.village_name AS villageName, " +
            "   IFNULL(h.household_cnt, 0) AS householdCount, " +
            "   IFNULL(f.facility_cnt, 0) AS facilityCount, " +
            "   IFNULL(fund.total_fund, 0) AS totalFund " +
            " FROM t_project_approval a " +
            " LEFT JOIN t_project_approval_declare d ON d.approval_id = a.id AND d.deleted = 0 " +
            " LEFT JOIN t_project_archive ar ON ar.approval_id = a.id AND ar.deleted = 0 " +
            " LEFT JOIN (" +
            "   SELECT declare_id, COUNT(*) AS household_cnt " +
            "   FROM t_project_approval_detail " +
            "   WHERE deleted = 0 AND detail_type = 'HOUSEHOLD' " +
            "   GROUP BY declare_id" +
            " ) h ON h.declare_id = d.id " +
            " LEFT JOIN (" +
            "   SELECT declare_id, COUNT(*) AS facility_cnt " +
            "   FROM t_project_approval_detail " +
            "   WHERE deleted = 0 AND detail_type = 'FACILITY' " +
            "   GROUP BY declare_id" +
            " ) f ON f.declare_id = d.id " +
            " LEFT JOIN (" +
            "   SELECT approval_id, SUM(amount) AS total_fund " +
            "   FROM t_project_fund " +
            "   WHERE deleted = 0 AND node_level = 1 AND fund_type = '2' " +
            "   GROUP BY approval_id" +
            " ) fund ON fund.approval_id = a.id " +
            " WHERE a.deleted = 0 AND a.status = 'APPROVED' " +
            " <if test='p.year != null and p.year != \"\"'>" +
            "   AND YEAR(a.submit_time) = #{p.year}" +
            " </if>" +
            " <if test='p.regionCodes != null and p.regionCodes.size() &gt; 0'>" +
            "   AND a.region_code IN " +
            "   <foreach collection='p.regionCodes' item='rc' open='(' separator=',' close=')'>" +
            "     #{rc}" +
            "   </foreach>" +
            " </if>" +
            " ORDER BY a.id DESC, d.id DESC" +
            "</script>")
    List<ProjectCycleRawVO> selectRawList(@Param("p") QueryParams p);

    /**
     * 查询审批通过但尚未归档的立项单（用于统计"待立项"/"已立项"中的已立项部分）
     * 同时查询尚未进入审批流程的申报单（用于"待立项"统计）
     */
    @Select("<script>" +
            " SELECT " +
            "   a.id AS approvalId, " +
            "   a.project_source AS projectSource, " +
            "   a.project_type AS projectType, " +
            "   a.status AS approvalStatus, " +
            "   a.accept_status AS acceptStatus, " +
            "   a.budget AS budget, " +
            "   a.region_code AS regionCode, " +
            "   a.submit_time AS submitTime, " +
            "   ar.create_time AS archiveCreateTime, " +
            "   d.id AS declareId, " +
            "   d.declare_category AS declareCategory, " +
            "   d.village_name AS villageName, " +
            "   IFNULL(h.household_cnt, 0) AS householdCount, " +
            "   IFNULL(f.facility_cnt, 0) AS facilityCount, " +
            "   IFNULL(fund.total_fund, 0) AS totalFund " +
            " FROM t_project_approval a " +
            " LEFT JOIN t_project_approval_declare d ON d.approval_id = a.id AND d.deleted = 0 " +
            " LEFT JOIN t_project_archive ar ON ar.approval_id = a.id AND ar.deleted = 0 " +
            " LEFT JOIN (" +
            "   SELECT declare_id, COUNT(*) AS household_cnt " +
            "   FROM t_project_approval_detail " +
            "   WHERE deleted = 0 AND detail_type = 'HOUSEHOLD' " +
            "   GROUP BY declare_id" +
            " ) h ON h.declare_id = d.id " +
            " LEFT JOIN (" +
            "   SELECT declare_id, COUNT(*) AS facility_cnt " +
            "   FROM t_project_approval_detail " +
            "   WHERE deleted = 0 AND detail_type = 'FACILITY' " +
            "   GROUP BY declare_id" +
            " ) f ON f.declare_id = d.id " +
            " LEFT JOIN (" +
            "   SELECT approval_id, SUM(amount) AS total_fund " +
            "   FROM t_project_fund " +
            "   WHERE deleted = 0 AND node_level = 1 AND fund_type = '2' " +
            "   GROUP BY approval_id" +
            " ) fund ON fund.approval_id = a.id " +
            " WHERE a.deleted = 0 " +  // 包含所有立项状态
            " <if test='p.regionCodes != null and p.regionCodes.size() &gt; 0'>" +
            "   AND a.region_code IN " +
            "   <foreach collection='p.regionCodes' item='rc' open='(' separator=',' close=')'>" +
            "     #{rc}" +
            "   </foreach>" +
            " </if>" +
            " ORDER BY a.id DESC, d.id DESC" +
            "</script>")
    List<ProjectCycleRawVO> selectRawListAllStatus(@Param("p") QueryParams p);

    /**
     * 查询施工状态聚合（项目级）
     * 取 t_project_construction.build_status 明细状态：NOT_STARTED / IN_PROGRESS / COMPLETED
     */
    @Select("SELECT approval_id AS approvalId, " +
            "  MAX(CASE WHEN build_status = 'IN_PROGRESS' THEN 1 ELSE 0 END) AS hasInProgress, " +
            "  MAX(CASE WHEN build_status = 'COMPLETED' THEN 1 ELSE 0 END) AS hasCompleted, " +
            "  COUNT(*) AS totalNodes, " +
            "  SUM(CASE WHEN build_status = 'COMPLETED' THEN 1 ELSE 0 END) AS completedNodes " +
            "FROM t_project_construction " +
            "WHERE deleted = 0 AND build_status IS NOT NULL " +
            "GROUP BY approval_id")
    List<ConstructionStat> selectConstructionStatus();

    /**
     * 查询验收状态聚合（明细级汇总，口径与施工状态一致）。
     *
     * <p>业务约束：同一明细允许多次验收（如未通过后整改再验收），这里只取每条明细
     * **最新一次**验收记录（accept_time、id 倒序第一条），历史 REJECTED 不能继续算作未通过，
     * 否则会出现"已整改通过但统计仍是未通过"的脏数。同时只统计 DETAIL 明细层级，
     * PROJECT / DECLARE 层级记录不参与明细状态推导。</p>
     *
     *   全部明细最新状态为 ACCEPTED → PASS（已验收）
     *   任一明细最新状态为 REJECTED → FAIL（未通过）
     *   其余（存在未验收明细）      → APPLYING（待验收）
     */
    @Select("SELECT t.approval_id AS approvalId, " +
            "  COUNT(*) AS totalAccepts, " +
            "  CASE " +
            "    WHEN SUM(CASE WHEN t.accept_status = 'REJECTED' THEN 1 ELSE 0 END) > 0 THEN 'FAIL' " +
            "    WHEN SUM(CASE WHEN t.accept_status = 'ACCEPTED' THEN 1 ELSE 0 END) = COUNT(*) THEN 'PASS' " +
            "    ELSE 'APPLYING' " +
            "  END AS latestProjectStatus " +
            "FROM (" +
            "  SELECT approval_id, detail_id, accept_status FROM (" +
            "    SELECT approval_id, detail_id, accept_status, " +
            "      ROW_NUMBER() OVER (PARTITION BY approval_id, detail_id " +
            "        ORDER BY accept_time DESC, id DESC) rn " +
            "    FROM t_project_acceptance " +
            "    WHERE deleted = 0 AND node_type = 'DETAIL' AND detail_id IS NOT NULL" +
            "  ) x WHERE x.rn = 1" +
            ") t " +
            "GROUP BY t.approval_id")
    List<AcceptanceStat> selectAcceptanceStatus();

    /**
     * 查询方案4/5专用明细：以立项明细（t_project_approval_detail）为主表，
     * LEFT JOIN 施工节点 / 验收明细节点。
     *
     * <p>主表换成立项明细的理由：刚从立项审批通过、还没在施工管理模块建过任何施工节点的明细行，
     * 旧 SQL 以 t_project_construction 为主表会直接 INNER 掉，导致"未开工"分组统计为 0。
     * 现在无论施工节点是否存在，每条审批通过的明细都出一行：
     *   - 有施工巡检节点 → 取最近一次 build_status（NOT_STARTED / IN_PROGRESS / COMPLETED）
     *   - 无施工巡检节点 → IFNULL 兜底为 NOT_STARTED，计入"未开工"分组
     *
     * 验收维度同理：有验收记录取最新 accept_status，无则兜底 PENDING（待验收）。</p>
     */
    @Select("<script>" +
            " SELECT " +
            "   a.id AS approvalId, " +
            "   a.approval_code AS approvalCode, " +
            "   a.project_name AS projectName, " +
            "   a.project_source AS projectSource, " +
            "   a.project_type AS projectType, " +
            "   a.status AS approvalStatus, " +
            "   a.accept_status AS acceptStatus, " +
            "   a.budget AS budget, " +
            "   a.region_code AS regionCode, " +
            "   a.submit_time AS submitTime, " +
            "   ar.create_time AS archiveCreateTime, " +
            "   d.id AS declareId, " +
            "   d.declare_category AS declareCategory, " +
            "   d.village_name AS villageName, " +
            "   cd.id AS detailId, " +
            "   cd.target_name AS detailTargetName, " +
            "   cd.detail_type AS detailType, " +
            "   IFNULL(c.build_status, 'NOT_STARTED') AS buildStatus, " +
            "   IFNULL(ac.accept_status, 'PENDING') AS acceptStatusDetail, " +
            "   CASE WHEN cd.detail_type = 'HOUSEHOLD' THEN 1 ELSE 0 END AS householdCount, " +
            "   CASE WHEN cd.detail_type = 'FACILITY' THEN 1 ELSE 0 END AS facilityCount, " +
            "   IFNULL(fund.total_fund, 0) AS totalFund " +
            // 主表换成立项明细，确保刚审批通过、还没建施工节点的明细也能出来
            " FROM t_project_approval_detail cd " +
            " INNER JOIN t_project_approval_declare d ON d.id = cd.declare_id AND d.deleted = 0 " +
            " INNER JOIN t_project_approval a ON a.id = d.approval_id AND a.deleted = 0 AND a.status = 'APPROVED' " +
            // LEFT JOIN 施工节点：一条 detail 理论上对应一条 node_level=3 节点；若有多条（巡检日志场景），
            // 子查询取 build_status 非空的最新一条，保证"最近的施工状态"。
            " LEFT JOIN (" +
            "   SELECT detail_id, " +
            "     MAX(CASE WHEN build_status IS NOT NULL THEN build_status END) AS build_status " +
            "   FROM t_project_construction " +
            "   WHERE deleted = 0 AND node_level = 3 " +
            "   GROUP BY detail_id" +
            " ) c ON c.detail_id = cd.id " +
            // 验收状态取每条明细最新一次 DETAIL 记录，避免历史 REJECTED 重复计入
            " LEFT JOIN (" +
            "   SELECT approval_id, detail_id, accept_status FROM (" +
            "     SELECT approval_id, detail_id, accept_status, " +
            "       ROW_NUMBER() OVER (PARTITION BY approval_id, detail_id " +
            "         ORDER BY accept_time DESC, id DESC) rn " +
            "     FROM t_project_acceptance " +
            "     WHERE deleted = 0 AND node_type = 'DETAIL' AND detail_id IS NOT NULL" +
            "   ) t WHERE t.rn = 1" +
            " ) ac ON ac.approval_id = a.id AND ac.detail_id = cd.id " +
            " LEFT JOIN t_project_archive ar ON ar.approval_id = a.id AND ar.deleted = 0 " +
            " LEFT JOIN (" +
            "   SELECT approval_id, SUM(amount) AS total_fund " +
            "   FROM t_project_fund " +
            "   WHERE deleted = 0 AND node_level = 1 AND fund_type = '2' " +
            "   GROUP BY approval_id" +
            " ) fund ON fund.approval_id = a.id " +
            // 已归档项目保留：施工/验收状态是项目生命周期的客观属性，归档不代表数据消失
            " WHERE cd.deleted = 0 " +
            " <if test='p.regionCodes != null and p.regionCodes.size() &gt; 0'>" +
            "   AND a.region_code IN " +
            "   <foreach collection='p.regionCodes' item='rc' open='(' separator=',' close=')'>" +
            "     #{rc}" +
            "   </foreach>" +
            " </if>" +
            " ORDER BY a.id DESC, cd.id DESC" +
            "</script>")
    List<ProjectCycleRawVO> selectStatusDetailRaw(@Param("p") QueryParams p);

    /** 施工状态聚合结果 */
    @lombok.Data
    class ConstructionStat {
        private Long approvalId;
        private Integer hasInProgress;
        private Integer hasCompleted;
        private Integer totalNodes;
        private Integer completedNodes;
    }

    /** 验收状态聚合结果 */
    @lombok.Data
    class AcceptanceStat {
        private Long approvalId;
        private Integer totalAccepts;
        /** 明细最新验收汇总状态：PASS 已验收 / FAIL 未通过 / APPLYING 待验收，无记录为 null */
        private String latestProjectStatus;
    }

    @lombok.Data
    class QueryParams {
        String year;
        List<String> regionCodes;
    }
}
