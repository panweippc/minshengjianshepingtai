package com.msjs.project.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.msjs.project.common.LoginUser;
import com.msjs.project.common.Result;
import com.msjs.project.common.UserContext;
import com.msjs.project.common.annotation.OperLog;
import com.msjs.project.common.crypto.SensitiveMaskUtils;
import com.msjs.project.entity.SysOperLog;
import com.msjs.project.service.SysOperLogService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.stream.Collectors;

/**
 * 操作日志切面
 * 全量留存 /api 下所有控制器调用：操作人、IP、时间、参数、结果、耗时，全程可追溯
 * 业务约束：参数中的密码字段不落地；文件流不序列化；参数截断2000字符
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class OperLogAspect {

    /** 参数最大留存长度 */
    private static final int PARAM_MAX_LEN = 2000;

    /** 敏感字段 JSON 匹配：字段名 + 字符串值（仅替换值，避免误伤长数字 ID） */
    private static final java.util.regex.Pattern SENSITIVE_FIELD_PATTERN = java.util.regex.Pattern.compile(
            "\"(headIdCard|idCard|idCardNo|contactPhone|phone|mobile|phoneNumber|bankCard|email|password|newPassword|oldPassword)\"\\s*:\\s*\"([^\"]*)\"");

    /**
     * 免记录接口：前端定时轮询的心跳型接口，非人工操作，
     * 若落审计会高频刷屏，掩盖真实的新增/修改/删除操作
     */
    private static final Set<String> IGNORE_URIS = Set.of(
            "/api/dashboard/screen"
    );

    /** HTTP请求方式 → 中文操作语义（RESTful规范：GET查询 POST新增 PUT修改 DELETE删除） */
    private static final Map<String, String> METHOD_OPERATION_MAP = Map.of(
            "GET", "查询",
            "POST", "新增",
            "PUT", "修改",
            "DELETE", "删除"
    );

    private final SysOperLogService operLogService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Around("execution(* com.msjs.project.controller..*.*(..))")
    public Object around(ProceedingJoinPoint joinPoint) throws Throwable {
        long start = System.currentTimeMillis();
        Object result = null;
        Throwable error = null;
        try {
            result = joinPoint.proceed();
            return result;
        } catch (Throwable t) {
            error = t;
            throw t;
        } finally {
            try {
                saveLog(joinPoint, result, error, System.currentTimeMillis() - start);
            } catch (Exception e) {
                // 日志写入失败不影响业务
                log.warn("操作日志写入失败", e);
            }
        }
    }

    private void saveLog(ProceedingJoinPoint joinPoint, Object result, Throwable error, long costMs) {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attrs == null) {
            return;
        }
        HttpServletRequest request = attrs.getRequest();
        // 心跳轮询接口不落审计，避免日志被查询流水刷屏
        if (IGNORE_URIS.contains(request.getRequestURI())) {
            return;
        }

        SysOperLog operLog = new SysOperLog();
        LoginUser user = UserContext.get();
        if (user != null) {
            operLog.setUserId(user.getUserId());
            operLog.setUsername(user.getUsername());
        }
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        OperLog anno = signature.getMethod().getAnnotation(OperLog.class);
        // 模块兜底优先级：@OperLog注解 > Controller类上的@Tag中文注解 > 类名
        Class<?> controllerClass = signature.getDeclaringType();
        Tag tag = controllerClass.getAnnotation(Tag.class);
        if (anno != null && !anno.module().isBlank()) {
            operLog.setModule(anno.module());
        } else if (tag != null && !tag.name().isBlank()) {
            operLog.setModule(tag.name());
        } else {
            operLog.setModule(controllerClass.getSimpleName());
        }
        // 操作兜底：@OperLog注解 > HTTP请求方式中文映射，避免日志出现英文方法名
        if (anno != null && !anno.operation().isBlank()) {
            operLog.setOperation(anno.operation());
        } else {
            operLog.setOperation(METHOD_OPERATION_MAP.getOrDefault(request.getMethod(), request.getMethod()));
        }
        operLog.setMethod(request.getMethod());
        operLog.setUrl(request.getRequestURI());
        operLog.setIp(request.getRemoteAddr());
        operLog.setParams(buildParams(joinPoint));
        if (error != null) {
            operLog.setResultCode(500);
            operLog.setErrorMsg(truncate(error.getMessage()));
        } else if (result instanceof Result<?> r) {
            operLog.setResultCode(r.getCode());
        } else {
            operLog.setResultCode(200);
        }
        operLog.setOperTime(LocalDateTime.now());
        operLog.setCostMs(costMs);
        operLogService.save(operLog);
    }

    /** 序列化请求参数：剔除文件流与敏感字段，截断存储 */
    private String buildParams(ProceedingJoinPoint joinPoint) {
        try {
            String json = Arrays.stream(joinPoint.getArgs())
                    .filter(a -> !(a instanceof MultipartFile) && !(a instanceof HttpServletRequest))
                    .map(a -> {
                        try {
                            return objectMapper.writeValueAsString(a);
                        } catch (Exception e) {
                            return String.valueOf(a);
                        }
                    })
                    .collect(Collectors.joining(","));
            return truncate(maskSensitiveFields(json));
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 敏感字段脱敏（等保三级：审计记录不得留存个人敏感信息明文）
     * 覆盖：密码、身份证号、手机号、邮箱、银行卡号。
     * 只对 JSON 字段值替换，避免雪花 ID 等长数字被误伤。
     */
    private String maskSensitiveFields(String json) {
        if (json == null || json.isEmpty()) {
            return json;
        }
        Matcher matcher = SENSITIVE_FIELD_PATTERN.matcher(json);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            String field = matcher.group(1);
            String value = matcher.group(2);
            String masked = maskValue(field, value);
            matcher.appendReplacement(sb, Matcher.quoteReplacement("\"" + field + "\":\"" + masked + "\""));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    /** 按字段类型选择脱敏策略（身份证/手机号复用统一脱敏工具，避免重复实现） */
    private String maskValue(String field, String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        String lower = field.toLowerCase();
        if (lower.contains("password")) {
            return "******";
        }
        if (lower.contains("idcard")) {
            return SensitiveMaskUtils.maskIdCard(value);
        }
        if (lower.contains("phone") || "mobile".equals(lower)) {
            return SensitiveMaskUtils.maskPhone(value);
        }
        if (lower.contains("bankcard")) {
            return maskKeep(value, 4, 4);
        }
        if (lower.contains("email")) {
            return maskKeep(value, 2, 0);
        }
        return value;
    }

    /** 保留前 prefix 位与后 suffix 位，中间掩码（银行卡、邮箱等审计日志字段） */
    private String maskKeep(String value, int prefix, int suffix) {
        if (value.length() <= prefix + suffix) {
            return "*".repeat(value.length());
        }
        return value.substring(0, prefix)
                + "*".repeat(value.length() - prefix - suffix)
                + value.substring(value.length() - suffix);
    }

    private String truncate(String s) {
        if (s == null) {
            return null;
        }
        return s.length() > PARAM_MAX_LEN ? s.substring(0, PARAM_MAX_LEN) : s;
    }
}
