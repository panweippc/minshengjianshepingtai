package com.msjs.project.common.crypto;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;

/**
 * 个人敏感信息加解密组件（户主身份证号、联系电话等）
 *
 * 安全约束：
 * 1. 算法固定 AES-256-GCM（JDK 自带，无需额外依赖），密文带完整性校验，防止篡改；
 * 2. 存储格式固定为 ENC:Base64(IV + 密文 + 认证标签)，前缀用于识别历史明文与幂等加密；
 * 3. IV 由 HMAC-SHA256(专用 IV 密钥, 明文) 派生，同一明文得到同一密文（确定性加密），
 *    以满足身份证号精确查询需求；不同明文 IV 不同，不存在 GCM IV 复用风险；
 * 4. 主密钥通过配置 security.sensitive-key 注入，生产环境必须使用环境变量 MSJS_SENSITIVE_KEY 覆盖，
 *    密钥变更会导致历史密文无法解密，禁止随意修改。
 */
@Slf4j
@Component
public class SensitiveDataCipher {

    /** 密文前缀：用于区分历史明文数据，并保证重复加密幂等 */
    private static final String CIPHER_PREFIX = "ENC:";
    /** GCM 推荐 IV 长度（字节） */
    private static final int IV_LENGTH = 12;
    /** GCM 认证标签长度（位） */
    private static final int TAG_LENGTH_BITS = 128;
    /** 加密变换 */
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";

    /** 供 MyBatis TypeHandler 等非 Spring 管理对象获取实例 */
    private static volatile SensitiveDataCipher instance;

    /** AES-256 数据密钥 */
    private final SecretKeySpec encryptKey;
    /** IV 派生专用密钥（HmacSHA256） */
    private final SecretKeySpec ivKey;

    public SensitiveDataCipher(@Value("${security.sensitive-key}") String masterKey) {
        if (masterKey == null || masterKey.isBlank()) {
            throw new IllegalStateException("敏感信息加密密钥 security.sensitive-key 未配置");
        }
        // 主密钥先做 SHA-256 归一化为 32 字节，再分别派生出数据密钥与 IV 密钥，避免同一密钥多用途
        byte[] keyMaterial = sha256(masterKey.getBytes(StandardCharsets.UTF_8));
        this.encryptKey = new SecretKeySpec(hmacSha256(keyMaterial, "msjs:sensitive:enc"), "AES");
        this.ivKey = new SecretKeySpec(hmacSha256(keyMaterial, "msjs:sensitive:iv"), "HmacSHA256");
        instance = this;
    }

    /** 获取全局实例（Spring 容器启动后可用） */
    public static SensitiveDataCipher getInstance() {
        SensitiveDataCipher local = instance;
        if (local == null) {
            throw new IllegalStateException("敏感信息加解密组件尚未初始化");
        }
        return local;
    }

    /**
     * 加密明文；空值原样返回，已加密内容不重复加密（幂等）
     */
    public String encrypt(String plainText) {
        if (plainText == null || plainText.isEmpty()) {
            return plainText;
        }
        if (isEncrypted(plainText)) {
            return plainText;
        }
        try {
            byte[] iv = deriveIv(plainText);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, encryptKey, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            byte[] cipherBytes = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            byte[] result = new byte[iv.length + cipherBytes.length];
            System.arraycopy(iv, 0, result, 0, iv.length);
            System.arraycopy(cipherBytes, 0, result, iv.length, cipherBytes.length);
            return CIPHER_PREFIX + Base64.getEncoder().encodeToString(result);
        } catch (Exception e) {
            throw new IllegalStateException("敏感信息加密失败", e);
        }
    }

    /**
     * 解密密文；空值原样返回，历史明文（无前缀）直接返回，保证平滑兼容存量数据
     */
    public String decrypt(String storedValue) {
        if (storedValue == null || storedValue.isEmpty()) {
            return storedValue;
        }
        if (!isEncrypted(storedValue)) {
            return storedValue;
        }
        try {
            byte[] raw = Base64.getDecoder().decode(storedValue.substring(CIPHER_PREFIX.length()));
            if (raw.length <= IV_LENGTH) {
                throw new IllegalArgumentException("密文长度非法");
            }
            byte[] iv = Arrays.copyOfRange(raw, 0, IV_LENGTH);
            byte[] cipherBytes = Arrays.copyOfRange(raw, IV_LENGTH, raw.length);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, encryptKey, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            return new String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.error("敏感信息解密失败，请确认 security.sensitive-key 与加密时一致");
            throw new IllegalStateException("敏感信息解密失败，请检查加密密钥配置", e);
        }
    }

    /** 判断是否为加密存储的值 */
    public boolean isEncrypted(String value) {
        return value != null && value.startsWith(CIPHER_PREFIX);
    }

    /** 由明文确定性派生 12 字节 IV，保证同一明文加密结果一致，可支持精确查询 */
    private byte[] deriveIv(String plainText) throws Exception {
        byte[] digest = hmacSha256(ivKey.getEncoded(), plainText);
        return Arrays.copyOf(digest, IV_LENGTH);
    }

    private static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 初始化失败", e);
        }
    }

    private static byte[] hmacSha256(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("HMAC-SHA256 计算失败", e);
        }
    }
}
