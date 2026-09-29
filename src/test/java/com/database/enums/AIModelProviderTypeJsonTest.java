package com.database.enums;

import com.database.dto.AIModelProviderEntryDTO;
import com.database.dto.AIModelSettingsDTO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// @AI-Begin n3Wf6 20260929 Claude Code
/**
 * 协议方言的 JSON 边界契约测试。
 *
 * <p>背景：枚举默认按「枚举名」序列化，会把 {@code doubao} 写成 {@code DOUBAO}；而前端下拉框选项
 * 与存储层用的都是 code，导致回显成原始值，且前端回传 {@code "doubao"} 时反序列化直接 400。
 * 本测试固定「JSON 一律用 code」的契约，并保留对旧枚举名的大小写不敏感兼容。
 */
class AIModelProviderTypeJsonTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("序列化输出 code 而非枚举名")
    void serializesAsCode() throws Exception {
        assertEquals("\"doubao\"", objectMapper.writeValueAsString(AIModelProviderType.DOUBAO));
        assertEquals("\"deepseek\"", objectMapper.writeValueAsString(AIModelProviderType.DEEPSEEK));
        assertEquals("\"generic\"", objectMapper.writeValueAsString(AIModelProviderType.GENERIC));
    }

    @Test
    @DisplayName("反序列化接受 code，并兼容旧的枚举名写法")
    void deserializesFromCodeAndLegacyName() throws Exception {
        assertEquals(AIModelProviderType.DOUBAO,
                objectMapper.readValue("\"doubao\"", AIModelProviderType.class));
        assertEquals(AIModelProviderType.DEEPSEEK,
                objectMapper.readValue("\"DEEPSEEK\"", AIModelProviderType.class));
    }

    @Test
    @DisplayName("未知方言回落 GENERIC 而不抛异常")
    void unknownCodeFallsBackToGeneric() throws Exception {
        assertEquals(AIModelProviderType.GENERIC,
                objectMapper.readValue("\"some-unknown-vendor\"", AIModelProviderType.class));
    }

    @Test
    @DisplayName("设置 DTO 往返：条目 type 以 code 形态出现在 JSON 中")
    void settingsDtoRoundTripsWithCodes() throws Exception {
        AIModelProviderEntryDTO entry = new AIModelProviderEntryDTO();
        entry.setId("doubao");
        entry.setName("豆包 (Doubao)");
        entry.setType(AIModelProviderType.DOUBAO);

        AIModelSettingsDTO settings = new AIModelSettingsDTO();
        settings.setEnabled(true);
        settings.setDefaultProvider("doubao");
        settings.setProviders(Collections.singletonList(entry));

        String json = objectMapper.writeValueAsString(settings);
        assertTrue(json.contains("\"type\":\"doubao\""), "JSON 应使用 code 形态：" + json);

        AIModelSettingsDTO parsed = objectMapper.readValue(json, AIModelSettingsDTO.class);
        assertEquals(AIModelProviderType.DOUBAO, parsed.getProviders().get(0).getType());
    }
}
// @AI-End n3Wf6 20260929 Claude Code
