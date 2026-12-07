package com.msjs.project.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

/**
 * 跨域配置（等保要求：仅允许可信来源访问）
 *
 * 默认仅放行本机开发端口与内网开发段，生产通过环境变量 CORS_ALLOWED_ORIGINS 配置正式域名，
 * 例如：CORS_ALLOWED_ORIGINS=https://msjs.example.com
 * 多个来源使用英文逗号分隔；禁止在生产使用通配符 "*"。
 */
@Configuration
public class CorsConfig {

    /** 允许的来源模式（支持通配，如 http://192.168.*:5174） */
    @Value("${cors.allowed-origin-patterns:http://localhost:5174,http://127.0.0.1:5174,"
            + "http://192.168.*:5174,http://10.*:5174,http://172.16.*:5174}")
    private String allowedOriginPatterns;

    @Bean
    public CorsFilter corsFilter() {
        CorsConfiguration config = new CorsConfiguration();
        for (String pattern : allowedOriginPatterns.split(",")) {
            String trimmed = pattern.trim();
            if (!trimmed.isEmpty()) {
                config.addAllowedOriginPattern(trimmed);
            }
        }
        config.addAllowedHeader("Authorization");
        config.addAllowedHeader("Content-Type");
        config.addAllowedMethod("GET");
        config.addAllowedMethod("POST");
        config.addAllowedMethod("PUT");
        config.addAllowedMethod("DELETE");
        config.addAllowedMethod("OPTIONS");
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return new CorsFilter(source);
    }
}
