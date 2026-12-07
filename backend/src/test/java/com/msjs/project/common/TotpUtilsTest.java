package com.msjs.project.common;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TOTP 动态口令单元测试
 */
class TotpUtilsTest {

    @Test
    void secretShouldBeBase32AndStable() {
        String secret = TotpUtils.generateSecret();
        assertNotNull(secret);
        assertEquals(32, secret.length());
        assertTrue(secret.matches("[A-Z2-7]+"));
    }

    @Test
    void verifyShouldAcceptCurrentWindowCode() throws Exception {
        String secret = TotpUtils.generateSecret();
        long counter = System.currentTimeMillis() / 1000 / 30;
        Method generate = TotpUtils.class.getDeclaredMethod("generate", String.class, long.class);
        generate.setAccessible(true);
        String code = (String) generate.invoke(null, secret, counter);
        assertTrue(TotpUtils.verify(secret, code));
    }

    @Test
    void verifyShouldRejectInvalidCode() {
        String secret = TotpUtils.generateSecret();
        assertFalse(TotpUtils.verify(secret, "abc"));
        assertFalse(TotpUtils.verify(secret, ""));
        assertFalse(TotpUtils.verify(null, "123456"));
    }

    @Test
    void otpauthUrlShouldContainSecret() {
        String secret = TotpUtils.generateSecret();
        String url = TotpUtils.buildOtpAuthUrl(secret, "admin");
        assertTrue(url.startsWith("otpauth://totp/"));
        assertTrue(url.contains("secret=" + secret));
    }
}
