package com.database.service.impl;

import com.database.dto.AIModelProviderEntryDTO;
import com.database.dto.AIModelSettingsDTO;
import com.database.dto.AIModelTestRequestDTO;
import com.database.enums.AIModelProviderType;
import com.database.exception.AiServiceException;
import com.database.model.SystemSettings;
import com.database.model.ai.AIModelProviderEntry;
import com.database.repository.SystemSettingsRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// @AI-Begin w2Hn5 20260929 Claude Code
/**
 * 通用 Provider 配置的查找与更新语义测试。
 *
 * <p>重点固定「未知 id 不再静默回落到 deepseek」这一行为变化 —— 旧实现的二元分支
 * 会把任何非 doubao 的名字都当成 deepseek，接入任意端点后必须消除。
 */
class AIModelConfigServiceImplLookupTest {

    private static final String TWO_PROVIDERS_JSON = "{\n"
            + "  \"enabled\": true,\n"
            + "  \"defaultProvider\": \"deepseek\",\n"
            + "  \"providers\": [\n"
            + "    {\"id\": \"deepseek\", \"name\": \"DeepSeek\", \"type\": \"deepseek\","
            + " \"apiKey\": \"sk-ds\", \"baseUrl\": \"https://api.deepseek.com\", \"model\": \"deepseek-chat\"},\n"
            + "    {\"id\": \"doubao\", \"name\": \"豆包 (Doubao)\", \"type\": \"doubao\","
            + " \"apiKey\": \"sk-db\", \"baseUrl\": \"https://ark.example.com/api/v3/\", \"model\": \"ep-2026\"}\n"
            + "  ],\n"
            + "  \"features\": {}\n"
            + "}";

    private SystemSettingsRepository repository;
    private SystemSettings storedRow;

    private AIModelConfigServiceImpl newService(String storedJson) {
        repository = mock(SystemSettingsRepository.class);
        storedRow = new SystemSettings();
        storedRow.setConfigKey(AIModelConfigServiceImpl.CONFIG_KEY);
        storedRow.setConfigValue(storedJson);
        when(repository.findByConfigKey(anyString())).thenReturn(Optional.of(storedRow));
        return new AIModelConfigServiceImpl(repository, new ObjectMapper(),
                mock(ApplicationEventPublisher.class));
    }

    private AIModelProviderEntryDTO entry(String id, AIModelProviderType type, String apiKey) {
        AIModelProviderEntryDTO dto = new AIModelProviderEntryDTO();
        dto.setId(id);
        dto.setType(type);
        dto.setApiKey(apiKey);
        dto.setBaseUrl("https://endpoint.example.com/v1");
        dto.setModel("some-model");
        return dto;
    }

    @Test
    @DisplayName("按 id 精确查找条目，未知 id 返回空而不是回落到 deepseek")
    void findEntryDoesNotFallBackToDeepseek() {
        AIModelConfigServiceImpl service = newService(TWO_PROVIDERS_JSON);

        assertTrue(service.findEntry("doubao").isPresent());
        assertEquals(AIModelProviderType.DOUBAO, service.findEntry("doubao").get().getType());
        assertFalse(service.findEntry("unknown-endpoint").isPresent());
        assertFalse(service.findEntry("").isPresent());
        assertFalse(service.findEntry(null).isPresent());
    }

    @Test
    @DisplayName("条目列表保持配置顺序，作为兜底优先级")
    void listProviderEntriesKeepsConfiguredOrder() {
        AIModelConfigServiceImpl service = newService(TWO_PROVIDERS_JSON);

        List<AIModelProviderEntry> entries = service.listProviderEntries();

        assertEquals(Arrays.asList("deepseek", "doubao"),
                Arrays.asList(entries.get(0).getId(), entries.get(1).getId()));
    }

    @Test
    @DisplayName("测试未保存的未知条目时不会借用其他条目的配置")
    void testUnknownProviderWithoutInlineConfigFails() {
        AIModelConfigServiceImpl service = newService(TWO_PROVIDERS_JSON);
        AIModelTestRequestDTO request = new AIModelTestRequestDTO();
        request.setProvider("unknown-endpoint");

        assertThrows(AiServiceException.class, () -> service.testProvider(request));
    }

    @Test
    @DisplayName("提交空 API Key 时保留已保存的密钥")
    void blankApiKeyKeepsStoredKey() throws Exception {
        AIModelConfigServiceImpl service = newService(TWO_PROVIDERS_JSON);
        AIModelSettingsDTO dto = new AIModelSettingsDTO();
        dto.setEnabled(true);
        dto.setDefaultProvider("deepseek");
        dto.setProviders(new ArrayList<>(Collections.singletonList(
                entry("deepseek", AIModelProviderType.DEEPSEEK, ""))));

        service.updateSettings(dto);

        assertEquals("sk-ds", savedProviderApiKey("deepseek"));
    }

    @Test
    @DisplayName("提交新 API Key 时覆盖已保存的密钥")
    void newApiKeyOverridesStoredKey() throws Exception {
        AIModelConfigServiceImpl service = newService(TWO_PROVIDERS_JSON);
        AIModelSettingsDTO dto = new AIModelSettingsDTO();
        dto.setEnabled(true);
        dto.setDefaultProvider("deepseek");
        dto.setProviders(new ArrayList<>(Collections.singletonList(
                entry("deepseek", AIModelProviderType.DEEPSEEK, "sk-new"))));

        service.updateSettings(dto);

        assertEquals("sk-new", savedProviderApiKey("deepseek"));
    }

    @Test
    @DisplayName("启用 AI 但没有任何条目时拒绝保存")
    void enablingWithoutProvidersIsRejected() {
        AIModelConfigServiceImpl service = newService(TWO_PROVIDERS_JSON);
        AIModelSettingsDTO dto = new AIModelSettingsDTO();
        dto.setEnabled(true);
        dto.setDefaultProvider("deepseek");
        dto.setProviders(new ArrayList<>());

        assertThrows(AiServiceException.class, () -> service.updateSettings(dto));
    }

    @Test
    @DisplayName("默认项指向已删除条目时自动改指第一条")
    void danglingDefaultProviderFallsBackToFirstEntry() {
        AIModelConfigServiceImpl service = newService(TWO_PROVIDERS_JSON);
        AIModelSettingsDTO dto = new AIModelSettingsDTO();
        dto.setEnabled(true);
        dto.setDefaultProvider("deepseek");
        dto.setProviders(new ArrayList<>(Collections.singletonList(
                entry("doubao", AIModelProviderType.DOUBAO, ""))));

        service.updateSettings(dto);

        assertEquals("doubao", service.getDefaultProvider());
        assertEquals("doubao", service.listProviderEntries().get(0).getId());
    }

    @Test
    @DisplayName("重复的条目 id 被拒绝")
    void duplicateProviderIdIsRejected() {
        AIModelConfigServiceImpl service = newService(TWO_PROVIDERS_JSON);
        AIModelSettingsDTO dto = new AIModelSettingsDTO();
        dto.setEnabled(true);
        dto.setDefaultProvider("dup");
        dto.setProviders(new ArrayList<>(Arrays.asList(
                entry("dup", AIModelProviderType.GENERIC, "sk-1"),
                entry("dup", AIModelProviderType.GENERIC, "sk-2"))));

        assertThrows(AiServiceException.class, () -> service.updateSettings(dto));
    }

    @Test
    @DisplayName("未提交 providers 字段时保留已存条目（局部更新不丢配置）")
    void omittedProvidersKeepsExistingEntries() {
        AIModelConfigServiceImpl service = newService(TWO_PROVIDERS_JSON);
        AIModelSettingsDTO dto = new AIModelSettingsDTO();
        dto.setEnabled(true);
        dto.setDefaultProvider("doubao");

        service.updateSettings(dto);

        assertEquals(2, service.listProviderEntries().size());
        assertEquals("doubao", service.getDefaultProvider());
    }

    private String savedProviderApiKey(String id) throws Exception {
        ArgumentCaptor<SystemSettings> captor = ArgumentCaptor.forClass(SystemSettings.class);
        verify(repository).save(captor.capture());
        com.fasterxml.jackson.databind.JsonNode root =
                new ObjectMapper().readTree(captor.getValue().getConfigValue());
        for (com.fasterxml.jackson.databind.JsonNode node : root.get("providers")) {
            if (id.equals(node.get("id").asText())) {
                return node.get("apiKey").asText();
            }
        }
        return null;
    }
}
// @AI-End w2Hn5 20260929 Claude Code
