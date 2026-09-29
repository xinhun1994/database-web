package com.database.service.impl;

import com.database.dto.AIModelProviderEntryDTO;
import com.database.dto.AIModelSettingsDTO;
import com.database.enums.AIModelProviderType;
import com.database.model.SystemSettings;
import com.database.repository.SystemSettingsRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// @AI-Begin r4Tk7 20260929 Claude Code
/**
 * 旧版 AI 配置（deepseek / doubao 两个固定字段）向通用 Provider 条目迁移的回归测试。
 *
 * <p>迁移的关键契约：条目 id 直接沿用旧 provider 名，因此 defaultProvider 无需翻译；
 * API Key 必须原样保留但绝不回显。
 */
class AIModelConfigServiceImplMigrationTest {

    private static final String LEGACY_JSON = "{\n"
            + "  \"enabled\": true,\n"
            + "  \"defaultProvider\": \"doubao\",\n"
            + "  \"deepseek\": {\"apiKey\": \"sk-ds\", \"baseUrl\": \"https://api.deepseek.com\","
            + " \"model\": \"deepseek-chat\", \"temperature\": 0.5, \"maxTokens\": 1024},\n"
            + "  \"doubao\": {\"apiKey\": \"sk-db\", \"baseUrl\": \"https://ark.example.com/api/v3/\","
            + " \"model\": \"ep-2026\", \"enableThinking\": false},\n"
            + "  \"features\": {\"sqlGeneration\": true, \"chat\": true}\n"
            + "}";

    private AIModelConfigServiceImpl newService(String storedJson) {
        SystemSettingsRepository repository = mock(SystemSettingsRepository.class);
        SystemSettings row = new SystemSettings();
        row.setConfigKey(AIModelConfigServiceImpl.CONFIG_KEY);
        row.setConfigValue(storedJson);
        when(repository.findByConfigKey(anyString())).thenReturn(Optional.of(row));
        return new AIModelConfigServiceImpl(repository, new ObjectMapper(),
                mock(ApplicationEventPublisher.class));
    }

    @Test
    @DisplayName("旧版双字段配置迁移为两条条目，id/type/密钥均正确保留")
    void legacyConfigMigratesIntoTwoEntries() {
        AIModelSettingsDTO settings = newService(LEGACY_JSON).getSettingsForAdmin();

        assertEquals(2, settings.getProviders().size());
        assertEquals("doubao", settings.getDefaultProvider());

        AIModelProviderEntryDTO deepseek = settings.getProviders().get(0);
        assertEquals("deepseek", deepseek.getId());
        assertEquals(AIModelProviderType.DEEPSEEK, deepseek.getType());
        assertEquals("https://api.deepseek.com", deepseek.getBaseUrl());
        assertEquals("deepseek-chat", deepseek.getModel());
        assertEquals(0.5, deepseek.getTemperature());
        assertEquals(1024, deepseek.getMaxTokens());

        AIModelProviderEntryDTO doubao = settings.getProviders().get(1);
        assertEquals("doubao", doubao.getId());
        assertEquals(AIModelProviderType.DOUBAO, doubao.getType());
        assertEquals("ep-2026", doubao.getModel());
        assertFalse(doubao.getEnableThinking());
    }

    @Test
    @DisplayName("旧版配置的 API Key 内部保留，但管理端 DTO 只回显“已配置”标记")
    void apiKeyIsKeptButNeverEchoed() {
        AIModelConfigServiceImpl service = newService(LEGACY_JSON);

        AIModelSettingsDTO settings = service.getSettingsForAdmin();
        for (AIModelProviderEntryDTO entry : settings.getProviders()) {
            assertEquals("", entry.getApiKey());
            assertTrue(entry.getApiKeyConfigured());
        }

        // 内部条目仍持有真实密钥，Provider 才可用
        String deepseekKey = service.findEntry("deepseek").orElseThrow().getConfig().getApiKey();
        assertEquals("sk-ds", deepseekKey);
    }

    @Test
    @DisplayName("只有豆包的旧版配置只迁出一条条目")
    void legacyConfigWithOnlyDoubaoMigratesOneEntry() {
        String json = "{\"enabled\": true, \"defaultProvider\": \"doubao\","
                + " \"doubao\": {\"apiKey\": \"sk-db\", \"baseUrl\": \"https://ark.example.com/api/v3/\","
                + " \"model\": \"ep-2026\"}}";

        AIModelSettingsDTO settings = newService(json).getSettingsForAdmin();

        assertEquals(1, settings.getProviders().size());
        assertEquals("doubao", settings.getProviders().get(0).getId());
        assertEquals("doubao", settings.getDefaultProvider());
    }

    @Test
    @DisplayName("新形态配置往返不复活条目：显式空数组保持为空")
    void emptyProviderListDoesNotResurrectEntries() {
        String json = "{\"enabled\": false, \"defaultProvider\": \"\", \"providers\": []}";

        AIModelSettingsDTO settings = newService(json).getSettingsForAdmin();

        assertNotNull(settings.getProviders());
        assertTrue(settings.getProviders().isEmpty());
        assertFalse(settings.getEnabled());
    }
}
// @AI-End r4Tk7 20260929 Claude Code
