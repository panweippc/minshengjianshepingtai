package com.msjs.project.common.crypto;

/**
 * 个人敏感信息脱敏工具
 * 列表类接口仅返回脱敏值，完整明文只在详情接口返回（受数据权限与操作审计约束）
 */
public final class SensitiveMaskUtils {

    /** 身份证号保留前 6 位（地区码）与后 4 位 */
    private static final int ID_CARD_PREFIX = 6;
    private static final int ID_CARD_SUFFIX = 4;
    /** 手机号保留前 3 位与后 4 位 */
    private static final int PHONE_PREFIX = 3;
    private static final int PHONE_SUFFIX = 4;

    private SensitiveMaskUtils() {
    }

    /** 身份证号脱敏：210101197503120011 → 210101********0011 */
    public static String maskIdCard(String value) {
        return mask(value, ID_CARD_PREFIX, ID_CARD_SUFFIX);
    }

    /** 联系电话脱敏：13900003001 → 139****3001 */
    public static String maskPhone(String value) {
        return mask(value, PHONE_PREFIX, PHONE_SUFFIX);
    }

    /** 通用脱敏：保留前 prefix 位与后 suffix 位，中间替换为 * */
    private static String mask(String value, int prefix, int suffix) {
        if (value == null || value.isBlank()) {
            return value;
        }
        String text = value.trim();
        if (text.length() <= prefix + suffix) {
            return "*".repeat(text.length());
        }
        return text.substring(0, prefix)
                + "*".repeat(text.length() - prefix - suffix)
                + text.substring(text.length() - suffix);
    }
}
