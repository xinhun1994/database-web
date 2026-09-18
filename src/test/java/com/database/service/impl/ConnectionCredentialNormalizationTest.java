package com.database.service.impl;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

// @AI-Begin Nc6Vw 20260918 Claude
/**
 * connection_config 三列（database/username/password）写入前的空串归一规则。
 *
 * 前端对 Kafka/Redis 连接会把这几个字段填成 ''，而达梦把 '' 当作 NULL；统一归一为 null
 * 才能让两种内部库存到同一个值。
 */
class ConnectionCredentialNormalizationTest {

    @Test
    @DisplayName("null 与空串都归一为 null")
    void nullAndEmptyBecomeNull() {
        assertNull(ConnectionServiceImpl.emptyToNull(null));
        assertNull(ConnectionServiceImpl.emptyToNull(""));
    }

    @Test
    @DisplayName("非空值原样返回")
    void keepsNonEmptyValues() {
        assertEquals("demo", ConnectionServiceImpl.emptyToNull("demo"));
        assertEquals("root", ConnectionServiceImpl.emptyToNull("root"));
    }

    @Test
    @DisplayName("不做 trim，纯空格与首尾带空格的密码都原样保留")
    void doesNotTrim() {
        assertEquals(" ", ConnectionServiceImpl.emptyToNull(" "));
        String padded = " p@ss ";
        assertSame(padded, ConnectionServiceImpl.emptyToNull(padded));
    }
}
// @AI-End Nc6Vw 20260918 Claude
