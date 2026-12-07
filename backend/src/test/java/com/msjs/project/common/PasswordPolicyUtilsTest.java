package com.msjs.project.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 口令策略单元测试
 */
class PasswordPolicyUtilsTest {

    @Test
    void shouldPassWhenPasswordMeetsPolicy() {
        assertDoesNotThrow(() -> PasswordPolicyUtils.validate("Msjs@2026A"));
        assertDoesNotThrow(() -> PasswordPolicyUtils.validate("Abc123!@#xyz"));
    }

    @Test
    void shouldRejectWhenTooShortOrTooLong() {
        assertThrows(BizException.class, () -> PasswordPolicyUtils.validate("Ab1!"));
        assertThrows(BizException.class,
                () -> PasswordPolicyUtils.validate("Ab1!" + "x".repeat(40)));
    }

    @Test
    void shouldRejectWhenCharacterKindsInsufficient() {
        assertThrows(BizException.class, () -> PasswordPolicyUtils.validate("abcdefgh"));
        assertThrows(BizException.class, () -> PasswordPolicyUtils.validate("12345678"));
    }

    @Test
    void shouldRejectWhenContainsWhitespaceOrChinese() {
        assertThrows(BizException.class, () -> PasswordPolicyUtils.validate("Abc 123!@#"));
        assertThrows(BizException.class, () -> PasswordPolicyUtils.validate("密码Abc123!"));
    }

    @Test
    void generatedPasswordShouldMeetPolicy() {
        String password = PasswordPolicyUtils.generateRandomPassword();
        assertDoesNotThrow(() -> PasswordPolicyUtils.validate(password));
    }
}
