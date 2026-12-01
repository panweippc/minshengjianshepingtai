package com.msjs.project.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.msjs.project.entity.SysRegion;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 行政区划 Mapper
 */
public interface SysRegionMapper extends BaseMapper<SysRegion> {

    /**
     * 统计有效区划编码数量（不含逻辑删除）
     */
    @Select("SELECT COUNT(*) FROM t_sys_region WHERE code = #{code} AND deleted = 0")
    long countActiveByCode(@Param("code") String code);

    /**
     * 物理清理已逻辑删除的同编码区划
     * 已删除区划不再占用编码，允许下次新增时复用相同编码
     */
    @Delete("DELETE FROM t_sys_region WHERE code = #{code} AND deleted = 1")
    int deleteDeletedByCode(@Param("code") String code);

    /**
     * 基于 parent_code 层级递归查询指定节点及其所有子孙节点的编码集合
     * 业务约束：数据权限计算不再依赖编码前缀匹配，避免用户随意设置编码后被误判为越权
     * 说明：MySQL 8.0 CTE 语法从本节点开始，逐层向下查找 parent_code 落在当前集合的记录
     */
    @Select("WITH RECURSIVE scope AS (" +
            "    SELECT code FROM t_sys_region WHERE code = #{code} AND deleted = 0" +
            "    UNION ALL" +
            "    SELECT r.code FROM t_sys_region r INNER JOIN scope s ON r.parent_code = s.code WHERE r.deleted = 0" +
            ") SELECT code FROM scope")
    List<String> selectSelfAndDescendantCodes(@Param("code") String code);
}
