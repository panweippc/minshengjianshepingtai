package com.msjs.project.common;

import com.msjs.project.mapper.SysRegionMapper;
import org.springframework.context.annotation.Configuration;

/**
 * DataScopeUtils 依赖注入桥接
 * 说明：DataScopeUtils 为 final 工具类（私有构造 + 静态方法），
 * 直接用 @Component 会触发 Lombok 构造器冲突且语义奇怪。
 * 本类在 Spring 容器启动完成后，通过 setter 把 SysRegionMapper 注入到静态字段，
 * 使 DataScopeUtils.resolveScopeCodes() 能在工具类内部自主完成区划后代查询。
 */
@Configuration
public class DataScopeUtilsConfig {

    public DataScopeUtilsConfig(SysRegionMapper regionMapper) {
        DataScopeUtils.setRegionMapper(regionMapper);
    }
}
