package com.msjs.project.common;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

/**
 * TOTP 动态口令工具（RFC 6238）
 *
 * 等保三级要求两种以上组合鉴别：本系统采用「登录口令 + TOTP 动态口令」双因素，
 * 用户使用支持 TOTP 的认证器（如 Google Authenticator、Microsoft Authenticator）扫码/手输密钥。
 * 纯 JDK 实现（HMAC-SHA1），不引入第三方依赖。
 */
public final class TotpUtils {

    /** Base32 字符表（RFC 4648） */
    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    /** 密钥字节数（160 位，RFC 4226 推荐） */
    private static final int SECRET_BYTES = 20;
    /** 动态口令位数 */
    private static final int DIGITS = 6;
    /** 时间步长（秒） */
    private static final int PERIOD_SECONDS = 30;
    /** 允许的时间窗偏差（前后各 1 个周期，容忍时钟误差） */
    private static final int WINDOW = 1;
    /** 模块取模基数 */
    private static final int MODULO = (int) Math.pow(10, DIGITS);

    private TotpUtils() {
    }

    /** 生成随机 Base32 密钥（不含填充符，便于认证器输入） */
    public static String generateSecret() {
        byte[] bytes = new byte[SECRET_BYTES];
        new SecureRandom().nextBytes(bytes);
        return base32Encode(bytes);
    }

    /** 生成 otpauth 协议地址，供认证器扫码或手动录入 */
    public static String buildOtpAuthUrl(String secret, String account) {
        String issuer = "民生建设项目管理平台";
        String label = URLEncoder.encode(issuer + ":" + account, StandardCharsets.UTF_8);
        return "otpauth://totp/" + label
                + "?secret=" + secret
                + "&issuer=" + URLEncoder.encode(issuer, StandardCharsets.UTF_8)
                + "&algorithm=SHA1&digits=" + DIGITS + "&period=" + PERIOD_SECONDS;
    }

    /**
     * 校验动态口令
     *
     * @param secret Base32 密钥
     * @param code   用户输入的 6 位口令
     * @return 是否匹配当前时间窗（允许前后各一个周期）
     */
    public static boolean verify(String secret, String code) {
        if (secret == null || secret.isBlank() || code == null || !code.matches("\\d{6}")) {
            return false;
        }
        long counter = System.currentTimeMillis() / 1000 / PERIOD_SECONDS;
        for (int offset = -WINDOW; offset <= WINDOW; offset++) {
            if (generate(secret, counter + offset).equals(code)) {
                return true;
            }
        }
        return false;
    }

    /** 按时间计数器生成 6 位口令 */
    private static String generate(String secret, long counter) {
        byte[] key = base32Decode(secret);
        byte[] data = new byte[8];
        for (int i = 7; i >= 0; i--) {
            data[i] = (byte) (counter & 0xFF);
            counter >>= 8;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] hash = mac.doFinal(data);
            // 动态截断（RFC 4226）
            int offset = hash[hash.length - 1] & 0x0F;
            int binary = ((hash[offset] & 0x7F) << 24)
                    | ((hash[offset + 1] & 0xFF) << 16)
                    | ((hash[offset + 2] & 0xFF) << 8)
                    | (hash[offset + 3] & 0xFF);
            return String.format("%0" + DIGITS + "d", binary % MODULO);
        } catch (Exception e) {
            throw new IllegalStateException("TOTP 计算失败", e);
        }
    }

    /** Base32 编码（无填充） */
    private static String base32Encode(byte[] data) {
        StringBuilder sb = new StringBuilder();
        int buffer = 0;
        int bitsLeft = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xFF);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                sb.append(BASE32_ALPHABET.charAt((buffer >> (bitsLeft - 5)) & 0x1F));
                bitsLeft -= 5;
            }
        }
        if (bitsLeft > 0) {
            sb.append(BASE32_ALPHABET.charAt((buffer << (5 - bitsLeft)) & 0x1F));
        }
        return sb.toString();
    }

    /** Base32 解码（兼容带/不带填充与空格） */
    private static byte[] base32Decode(String text) {
        String normalized = text.replace("=", "").replace(" ", "").toUpperCase();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int buffer = 0;
        int bitsLeft = 0;
        for (char c : normalized.toCharArray()) {
            int value = BASE32_ALPHABET.indexOf(c);
            if (value < 0) {
                throw new IllegalArgumentException("非法的 Base32 密钥");
            }
            buffer = (buffer << 5) | value;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                out.write((buffer >> (bitsLeft - 8)) & 0xFF);
                bitsLeft -= 8;
            }
        }
        return out.toByteArray();
    }
}
