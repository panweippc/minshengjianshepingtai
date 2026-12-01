package com.msjs.project.common;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.msjs.project.entity.SysRegion;
import com.msjs.project.mapper.SysRegionMapper;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 数据权限工具类
 * 业务约束：按当前登录用户的数据权限范围，为查询追加区划过滤条件
 * 安全要求：非全部范围用户未绑定区划时按空条件查询，避免越权读取全量数据
 *
 * 修复说明：数据权限范围不再使用 LIKE 前缀匹配判断下级（该方案依赖编码前缀规律，
 * 当区划编码允许用户自定义任意值时，会导致 parent_code 正确关联的下级节点被误判为越权）。
 * 现统一改为：基于 parent_code 层级递归查得"本节点 + 所有子孙节点"的 code 集合，再用 IN 过滤。
 *
 * 注：本类保持纯工具类形式（final + 私有构造 + 静态方法），
 * SysRegionMapper 通过 DataScopeUtilsConfig 在 Spring 启动时 setter 注入，
 * 这样可以做到方法签名不变、调用方零改动，所有现有 applyRegionScope / canAccessRegion 调用自动生效。
 */
@Slf4j
public final class DataScopeUtils {

    private static SysRegionMapper regionMapper;

    private DataScopeUtils() {
    }

    /**
     * 注入 SysRegionMapper（由 DataScopeUtilsConfig 在 Spring 容器初始化完成后调用）
     */
    static void setRegionMapper(SysRegionMapper mapper) {
        regionMapper = mapper;
    }

    /**
     * 为 Lambda 查询追加区划过滤（含自身 + 全部下级）
     */
    public static <T> void applyRegionScope(LambdaQueryWrapper<T> wrapper, SFunction<T, String> regionColumn) {
        List<String> scopeCodes = resolveScopeCodes();
        applyRegionScopeCodes(wrapper, regionColumn, scopeCodes);
    }

    /**
     * 为原生列名查询追加区划过滤（用于分组统计等无法使用 Lambda 的场景）
     */
    public static void applyRegionScope(QueryWrapper<?> wrapper, String regionColumnName) {
        List<String> scopeCodes = resolveScopeCodes();
        if (scopeCodes == null) {
            return;
        }
        if (scopeCodes.isEmpty()) {
            wrapper.apply(regionColumnName + " = '__NO_MATCH__'");
            return;
        }
        wrapper.in(regionColumnName, scopeCodes);
    }

    /**
     * 判断当前登录用户是否可访问指定区划的数据
     */
    public static boolean canAccessRegion(String regionCode) {
        List<String> scopeCodes = resolveScopeCodes();
        if (scopeCodes == null) {
            return true;
        }
        if (scopeCodes.isEmpty()) {
            return false;
        }
        String target = regionCode == null ? "" : regionCode.trim();
        return scopeCodes.contains(target);
    }

    /**
     * 直接按 scopeCodes 集合对 Lambda 查询追加 IN 过滤（方便外部解析后复用）
     *
     * @param scopeCodes null 表示 DATA_SCOPE_ALL 全量放行；空集合强制过滤为空
     */
    public static <T> void applyRegionScopeCodes(LambdaQueryWrapper<T> wrapper,
                                                   SFunction<T, String> regionColumn,
                                                   List<String> scopeCodes) {
        if (scopeCodes == null) {
            return;
        }
        if (scopeCodes.isEmpty()) {
            wrapper.eq(regionColumn, "__NO_MATCH__");
            return;
        }
        wrapper.in(regionColumn, scopeCodes);
    }

    /**
     * 解析当前登录用户可访问的区划编码集合（含自身 + 所有子孙）。
     * <ul>
     *   <li>返回 null 表示 DATA_SCOPE_ALL，调用方应直接放行；</li>
     *   <li>返回空列表表示用户未绑定区划，调用方应强制过滤为空；</li>
     *   <li>非空列表：调用方用 IN 做过滤。</li>
     * </ul>
     */
    public static List<String> resolveScopeCodes() {
        LoginUser user = UserContext.get();
        if (user == null || user.getDataScope() == null || user.getDataScope() == Constants.DATA_SCOPE_ALL) {
            return null;
        }
        String regionCode = user.getRegionCode();
        if (regionCode == null || regionCode.isBlank()) {
            return Collections.emptyList();
        }
        String code = regionCode.trim();
        if (user.getDataScope() == Constants.DATA_SCOPE_REGION_AND_CHILDREN) {
            // 先尝试数据库 CTE 递归（MySQL 8.0 支持）
            if (regionMapper != null) {
                try {
                    List<String> fromCte = regionMapper.selectSelfAndDescendantCodes(code);
                    if (fromCte != null && !fromCte.isEmpty()) {
                        return fromCte;
                    }
                } catch (Exception e) {
                    log.debug("DataScopeUtils: CTE 递归后代失败，回退内存递归 - {}", e.getMessage());
                }
                try {
                    List<SysRegion> all = regionMapper.selectList(new LambdaQueryWrapper<SysRegion>()
                            .orderByAsc(SysRegion::getLevel)
                            .orderByAsc(SysRegion::getSort));
                    Set<String> targets = new HashSet<>();
                    collectDescendantsMemory(all, code, targets);
                    if (!targets.isEmpty()) {
                        return new ArrayList<>(targets);
                    }
                } catch (Exception e) {
                    log.warn("DataScopeUtils: 内存递归后代失败 - {}", e.getMessage());
                }
            } else {
                log.warn("DataScopeUtils: SysRegionMapper 未注入，降级为仅本区权限");
            }
            return Collections.singletonList(code);
        }
        return Collections.singletonList(code);
    }

    /** 内存递归收集本级 + 全部后代（基于 parent_code 匹配，不依赖编码前缀） */
    private static void collectDescendantsMemory(List<SysRegion> all, String parentCode, Set<String> out) {
        out.add(parentCode);
        for (SysRegion r : all) {
            if (parentCode.equals(r.getParentCode())) {
                collectDescendantsMemory(all, r.getCode(), out);
            }
        }
    }
}
