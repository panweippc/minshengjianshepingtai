package com.msjs.project.common;

import com.msjs.project.common.crypto.SensitiveMaskUtils;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 敏感信息脱敏单元测试
 */
class SensitiveMaskUtilsTest {

    @Test
    void shouldMaskIdCard() {
        assertEquals("210101********0011", SensitiveMaskUtils.maskIdCard("210101197503120011"));
    }

    @Test
    void shouldMaskPhone() {
        assertEquals("139****3001", SensitiveMaskUtils.maskPhone("13900003001"));
    }

    @Test
    void shouldKeepEmptyValue() {
        assertNull(SensitiveMaskUtils.maskPhone(null));
        assertEquals("", SensitiveMaskUtils.maskIdCard(""));
    }

    @Test
    void shortValueShouldBeFullyMasked() {
        assertEquals("****", SensitiveMaskUtils.maskPhone("1234"));
    }
}
