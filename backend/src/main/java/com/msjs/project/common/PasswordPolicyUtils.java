package com.msjs.project.common;

import java.util.regex.Pattern;

/**
 * 口令策略校验工具
 *
 * 等保三级要求：口令长度不少于 8 位，且包含大小写字母、数字、特殊字符中的三类以上；
 * 禁止使用空白字符与中文，避免终端/浏览器编码差异导致登录异常。
 */
public final class PasswordPolicyUtils {

    /** 大写字母 */
    private static final Pattern UPPER = Pattern.compile("[A-Z]");
    /** 小写字母 */
    private static final Pattern LOWER = Pattern.compile("[a-z]");
    /** 数字 */
    private static final Pattern DIGIT = Pattern.compile("[0-9]");
    /** 特殊字符（非字母数字） */
    private static final Pattern SPECIAL = Pattern.compile("[^A-Za-z0-9]");
    /** 空白字符与中文 */
    private static final Pattern ILLEGAL = Pattern.compile("[\\s\\u4e00-\\u9fa5]");

    private PasswordPolicyUtils() {
    }

    /**
     * 校验密码复杂度，不满足时抛出业务异常
     *
     * @param password 明文密码
     */
    public static void validate(String password) {
        if (password == null || password.isBlank()) {
            throw new BizException("密码不能为空");
        }
        if (password.length() < Constants.PASSWORD_MIN_LENGTH
                || password.length() > Constants.PASSWORD_MAX_LENGTH) {
            throw new BizException("密码长度须为" + Constants.PASSWORD_MIN_LENGTH
                    + "-" + Constants.PASSWORD_MAX_LENGTH + "位");
        }
        if (ILLEGAL.matcher(password).find()) {
            throw new BizException("密码不能包含空格或中文字符");
        }
        int kinds = 0;
        if (UPPER.matcher(password).find()) {
            kinds++;
        }
        if (LOWER.matcher(password).find()) {
            kinds++;
        }
        if (DIGIT.matcher(password).find()) {
            kinds++;
        }
        if (SPECIAL.matcher(password).find()) {
            kinds++;
        }
        if (kinds < 3) {
            throw new BizException("密码须包含大写字母、小写字母、数字、特殊字符中的至少三类");
        }
    }

    /**
     * 生成满足策略的随机初始密码（用于内置管理员首次初始化）
     * 固定包含大写、小写、数字、特殊字符各至少一位，长度 16 位。
     */
    public static String generateRandomPassword() {
        String upper = "ABCDEFGHJKLMNPQRSTUVWXYZ";
        String lower = "abcdefghijkmnpqrstuvwxyz";
        String digit = "23456789";
        String special = "@#$%&*!?";
        java.security.SecureRandom random = new java.security.SecureRandom();
        StringBuilder sb = new StringBuilder(16);
        sb.append(upper.charAt(random.nextInt(upper.length())));
        sb.append(lower.charAt(random.nextInt(lower.length())));
        sb.append(digit.charAt(random.nextInt(digit.length())));
        sb.append(special.charAt(random.nextInt(special.length())));
        String all = upper + lower + digit + special;
        while (sb.length() < 16) {
            sb.append(all.charAt(random.nextInt(all.length())));
        }
        // 打乱顺序，避免固定前缀规律
        char[] chars = sb.toString().toCharArray();
        for (int i = chars.length - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            char tmp = chars[i];
            chars[i] = chars[j];
            chars[j] = tmp;
        }
        return new String(chars);
    }
}
