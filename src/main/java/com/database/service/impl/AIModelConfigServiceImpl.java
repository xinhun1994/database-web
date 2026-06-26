package com.database.service.impl;

import com.database.dto.AIModelProviderConfigDTO;
import com.database.dto.AIModelSettingsDTO;
import com.database.dto.AIModelListModelsRequestDTO;
import com.database.dto.AIModelOptionDTO;
import com.database.dto.AIFeatureFlagsDTO;
import com.database.exception.AiServiceException;
import com.database.model.SystemSettings;
import com.database.model.ai.AIModelProviderRuntimeConfig;
import com.database.repository.SystemSettingsRepository;
import com.database.service.AIModelConfigService;
import com.database.service.ai.LLMProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class AIModelConfigServiceImpl implements AIModelConfigService {

    static final String CONFIG_KEY = "ai.model.settings";

    private final SystemSettingsRepository repository;
    private final ObjectMapper objectMapper;
    private final List<LLMProvider> llmProviders;
    private final ApplicationEventPublisher eventPublisher;

    @Value("${ai.enabled:true}")
    private boolean yamlEnabled;

    @Value("${ai.default-provider:deepseek}")
    private String yamlDefaultProvider;

    @Value("${ai.deepseek.api-key:}")
    private String yamlDeepseekApiKey;
    @Value("${ai.deepseek.base-url:https://api.deepseek.com}")
    private String yamlDeepseekBaseUrl;
    @Value("${ai.deepseek.model:deepseek-chat}")
    private String yamlDeepseekModel;
    @Value("${ai.deepseek.temperature:0.3}")
    private Double yamlDeepseekTemperature;
    @Value("${ai.deepseek.max-tokens:2000}")
    private Integer yamlDeepseekMaxTokens;
    @Value("${ai.deepseek.connect-timeout:10000}")
    private Integer yamlDeepseekConnectTimeout;
    @Value("${ai.deepseek.read-timeout:120000}")
    private Integer yamlDeepseekReadTimeout;
    @Value("${ai.deepseek.write-timeout:30000}")
    private Integer yamlDeepseekWriteTimeout;
    @Value("${ai.deepseek.retry-count:2}")
    private Integer yamlDeepseekRetryCount;

    @Value("${ai.doubao.api-key:}")
    private String yamlDoubaoApiKey;
    @Value("${ai.doubao.base-url:https://ark.cn-beijing.volces.com/api/v3/}")
    private String yamlDoubaoBaseUrl;
    @Value("${ai.doubao.model:}")
    private String yamlDoubaoModel;
    @Value("${ai.doubao.temperature:0.3}")
    private Double yamlDoubaoTemperature;
    @Value("${ai.doubao.max-tokens:2000}")
    private Integer yamlDoubaoMaxTokens;
    @Value("${ai.doubao.connect-timeout:10000}")
    private Integer yamlDoubaoConnectTimeout;
    @Value("${ai.doubao.read-timeout:120000}")
    private Integer yamlDoubaoReadTimeout;
    @Value("${ai.doubao.write-timeout:30000}")
    private Integer yamlDoubaoWriteTimeout;
    @Value("${ai.doubao.retry-count:2}")
    private Integer yamlDoubaoRetryCount;
    @Value("${ai.doubao.enable-thinking:true}")
    private Boolean yamlDoubaoEnableThinking;

    @Value("${ai.features.sql-generation:true}")
    private boolean yamlSqlGeneration;
    @Value("${ai.features.sql-optimization:true}")
    private boolean yamlSqlOptimization;
    @Value("${ai.features.query-analysis:true}")
    private boolean yamlQueryAnalysis;
    @Value("${ai.features.chat:true}")
    private boolean yamlChat;
    @Value("${ai.features.sql-audit:true}")
    private boolean yamlSqlAudit;
    @Value("${ai.features.error-fix:true}")
    private boolean yamlErrorFix;
    @Value("${ai.features.autocomplete:false}")
    private boolean yamlAutocomplete;
    @Value("${ai.features.insights:false}")
    private boolean yamlInsights;
    @Value("${ai.audit.enforce-on-execute:false}")
    private boolean yamlAuditEnforceOnExecute;

    private volatile StoredAIModelSettings cachedSettings;

    @Override
    public AIModelSettingsDTO getSettingsForAdmin() {
        StoredAIModelSettings stored = loadEffectiveSettings();
        AIModelSettingsDTO dto = new AIModelSettingsDTO();
        dto.setEnabled(stored.isEnabled());
        dto.setDefaultProvider(stored.getDefaultProvider());
        dto.setDeepseek(toProviderDto(stored.getDeepseek(), true));
        dto.setDoubao(toProviderDto(stored.getDoubao(), true));
        dto.setFeatures(toFeatureDto(stored.getFeatures()));
        return dto;
    }

    @Override
    @Transactional
    public void updateSettings(AIModelSettingsDTO dto) {
        StoredAIModelSettings current = loadEffectiveSettings();
        StoredAIModelSettings next = new StoredAIModelSettings();
        next.setEnabled(Boolean.TRUE.equals(dto.getEnabled()));
        next.setDefaultProvider(StringUtils.defaultIfBlank(dto.getDefaultProvider(), yamlDefaultProvider));
        next.setDeepseek(mergeProvider(current.getDeepseek(), dto.getDeepseek(), yamlDeepseekDefaults()));
        next.setDoubao(mergeProvider(current.getDoubao(), dto.getDoubao(), yamlDoubaoDefaults()));
        next.setFeatures(mergeFeatures(dto.getFeatures()));
        saveStoredSettings(next);
        cachedSettings = next;
        eventPublisher.publishEvent(new AIModelConfigChangedEvent());
        log.info("AI 大模型配置已更新: enabled={}, defaultProvider={}", next.isEnabled(), next.getDefaultProvider());
    }

    @Override
    public boolean isEnabled() {
        return loadEffectiveSettings().isEnabled();
    }

    @Override
    public String getDefaultProvider() {
        return loadEffectiveSettings().getDefaultProvider();
    }

    @Override
    public boolean isSqlGenerationEnabled() {
        return isEnabled() && flag(loadEffectiveSettings().getFeatures(), StoredFeatureFlags::getSqlGeneration);
    }

    @Override
    public boolean isSqlOptimizationEnabled() {
        return isEnabled() && flag(loadEffectiveSettings().getFeatures(), StoredFeatureFlags::getSqlOptimization);
    }

    @Override
    public boolean isQueryAnalysisEnabled() {
        return isEnabled() && flag(loadEffectiveSettings().getFeatures(), StoredFeatureFlags::getQueryAnalysis);
    }

    @Override
    public boolean isChatEnabled() {
        return isEnabled() && flag(loadEffectiveSettings().getFeatures(), StoredFeatureFlags::getChat);
    }

    @Override
    public boolean isSqlAuditEnabled() {
        return isEnabled() && flag(loadEffectiveSettings().getFeatures(), StoredFeatureFlags::getSqlAudit);
    }

    @Override
    public boolean isErrorFixEnabled() {
        return isEnabled() && flag(loadEffectiveSettings().getFeatures(), StoredFeatureFlags::getErrorFix);
    }

    @Override
    public boolean isAutocompleteEnabled() {
        return isEnabled() && flag(loadEffectiveSettings().getFeatures(), StoredFeatureFlags::getAutocomplete);
    }

    @Override
    public boolean isInsightsEnabled() {
        return isEnabled() && flag(loadEffectiveSettings().getFeatures(), StoredFeatureFlags::getInsights);
    }

    @Override
    public boolean isAuditEnforceOnExecute() {
        return flag(loadEffectiveSettings().getFeatures(), StoredFeatureFlags::getAuditEnforceOnExecute);
    }

    private boolean flag(StoredFeatureFlags features, java.util.function.Function<StoredFeatureFlags, Boolean> getter) {
        if (features == null) {
            return false;
        }
        Boolean value = getter.apply(features);
        return Boolean.TRUE.equals(value);
    }

    @Override
    public AIModelProviderRuntimeConfig getProviderConfig(String providerName) {
        StoredAIModelSettings stored = loadEffectiveSettings();
        StoredProviderConfig source = "doubao".equalsIgnoreCase(providerName)
                ? stored.getDoubao()
                : stored.getDeepseek();
        return toRuntime(source);
    }

    @Override
    public void testProvider(String providerName) {
        LLMProvider provider = llmProviders.stream()
                .filter(p -> p.getName().equalsIgnoreCase(providerName))
                .findFirst()
                .orElseThrow(() -> AiServiceException.badRequest("不支持的 Provider: " + providerName));
        if (!provider.isAvailable()) {
            throw AiServiceException.providerUnavailable("Provider 未配置完整或 API Key 无效: " + providerName);
        }
        try {
            com.database.dto.ai.LLMRequest request = new com.database.dto.ai.LLMRequest();
            request.setMessages(java.util.Collections.singletonList(
                    new com.database.dto.ai.Message("user", "回复 OK")
            ));
            request.setMaxTokens(10);
            request.setTemperature(0.0);
            com.database.dto.ai.LLMResponse response = provider.chat(request);
            if (response == null || StringUtils.isBlank(response.getContent())) {
                throw AiServiceException.providerUnavailable("Provider 测试失败：未收到有效响应");
            }
        } catch (AiServiceException e) {
            throw e;
        } catch (Exception e) {
            throw AiServiceException.providerUnavailable("Provider 测试失败: " + e.getMessage(), e);
        }
    }

    @Override
    public List<AIModelOptionDTO> listModels(AIModelListModelsRequestDTO request) {
        String providerName = request.getProvider();
        LLMProvider provider = llmProviders.stream()
                .filter(p -> p.getName().equalsIgnoreCase(providerName))
                .findFirst()
                .orElseThrow(() -> AiServiceException.badRequest("不支持的 Provider: " + providerName));

        AIModelProviderRuntimeConfig saved = getProviderConfig(providerName);
        AIModelProviderRuntimeConfig runtime = new AIModelProviderRuntimeConfig();
        runtime.setApiKey(StringUtils.isNotBlank(request.getApiKey()) ? request.getApiKey() : saved.getApiKey());
        runtime.setBaseUrl(StringUtils.isNotBlank(request.getBaseUrl()) ? request.getBaseUrl() : saved.getBaseUrl());
        runtime.setConnectTimeout(saved.getConnectTimeout());
        runtime.setReadTimeout(saved.getReadTimeout());
        runtime.setWriteTimeout(saved.getWriteTimeout());

        return provider.listModels(runtime);
    }

    private StoredAIModelSettings loadEffectiveSettings() {
        StoredAIModelSettings local = cachedSettings;
        if (local != null) {
            return local;
        }
        synchronized (this) {
            if (cachedSettings != null) {
                return cachedSettings;
            }
            cachedSettings = loadFromDbOrYaml();
            return cachedSettings;
        }
    }

    private StoredAIModelSettings loadFromDbOrYaml() {
        Optional<SystemSettings> optional = repository.findByConfigKey(CONFIG_KEY);
        if (optional.isPresent() && StringUtils.isNotBlank(optional.get().getConfigValue())) {
            try {
                StoredAIModelSettings stored = objectMapper.readValue(
                        optional.get().getConfigValue(), StoredAIModelSettings.class);
                return mergeWithYamlDefaults(stored);
            } catch (Exception e) {
                log.warn("解析 AI 大模型配置失败，回退到 yml 默认值: {}", e.getMessage());
            }
        }
        return buildFromYamlOnly();
    }

    private StoredAIModelSettings buildFromYamlOnly() {
        StoredAIModelSettings stored = new StoredAIModelSettings();
        stored.setEnabled(yamlEnabled);
        stored.setDefaultProvider(yamlDefaultProvider);
        stored.setDeepseek(yamlDeepseekDefaults());
        stored.setDoubao(yamlDoubaoDefaults());
        stored.setFeatures(yamlFeatureDefaults());
        return stored;
    }

    private StoredFeatureFlags yamlFeatureDefaults() {
        StoredFeatureFlags f = new StoredFeatureFlags();
        f.setSqlGeneration(yamlSqlGeneration);
        f.setSqlOptimization(yamlSqlOptimization);
        f.setQueryAnalysis(yamlQueryAnalysis);
        f.setChat(yamlChat);
        f.setSqlAudit(yamlSqlAudit);
        f.setErrorFix(yamlErrorFix);
        f.setAutocomplete(yamlAutocomplete);
        f.setInsights(yamlInsights);
        f.setAuditEnforceOnExecute(yamlAuditEnforceOnExecute);
        return f;
    }

    private StoredAIModelSettings mergeWithYamlDefaults(StoredAIModelSettings stored) {
        StoredAIModelSettings yaml = buildFromYamlOnly();
        if (stored.getDeepseek() == null) {
            stored.setDeepseek(yaml.getDeepseek());
        } else {
            fillProviderDefaults(stored.getDeepseek(), yaml.getDeepseek());
        }
        if (stored.getDoubao() == null) {
            stored.setDoubao(yaml.getDoubao());
        } else {
            fillProviderDefaults(stored.getDoubao(), yaml.getDoubao());
        }
        if (StringUtils.isBlank(stored.getDefaultProvider())) {
            stored.setDefaultProvider(yaml.getDefaultProvider());
        }
        if (stored.getFeatures() == null) {
            stored.setFeatures(yaml.getFeatures());
        } else {
            fillFeatureDefaults(stored.getFeatures(), yaml.getFeatures());
        }
        return stored;
    }

    private void fillFeatureDefaults(StoredFeatureFlags target, StoredFeatureFlags defaults) {
        if (target.getSqlGeneration() == null) {
            target.setSqlGeneration(defaults.getSqlGeneration());
        }
        if (target.getSqlOptimization() == null) {
            target.setSqlOptimization(defaults.getSqlOptimization());
        }
        if (target.getQueryAnalysis() == null) {
            target.setQueryAnalysis(defaults.getQueryAnalysis());
        }
        if (target.getChat() == null) {
            target.setChat(defaults.getChat());
        }
        if (target.getSqlAudit() == null) {
            target.setSqlAudit(defaults.getSqlAudit());
        }
        if (target.getErrorFix() == null) {
            target.setErrorFix(defaults.getErrorFix());
        }
        if (target.getAutocomplete() == null) {
            target.setAutocomplete(defaults.getAutocomplete());
        }
        if (target.getInsights() == null) {
            target.setInsights(defaults.getInsights());
        }
        if (target.getAuditEnforceOnExecute() == null) {
            target.setAuditEnforceOnExecute(defaults.getAuditEnforceOnExecute());
        }
    }

    private StoredFeatureFlags mergeFeatures(AIFeatureFlagsDTO dto) {
        StoredFeatureFlags merged = new StoredFeatureFlags();
        if (dto == null) {
            return yamlFeatureDefaults();
        }
        merged.setSqlGeneration(Boolean.TRUE.equals(dto.getSqlGeneration()));
        merged.setSqlOptimization(Boolean.TRUE.equals(dto.getSqlOptimization()));
        merged.setQueryAnalysis(Boolean.TRUE.equals(dto.getQueryAnalysis()));
        merged.setChat(Boolean.TRUE.equals(dto.getChat()));
        merged.setSqlAudit(Boolean.TRUE.equals(dto.getSqlAudit()));
        merged.setErrorFix(Boolean.TRUE.equals(dto.getErrorFix()));
        merged.setAutocomplete(Boolean.TRUE.equals(dto.getAutocomplete()));
        merged.setInsights(Boolean.TRUE.equals(dto.getInsights()));
        merged.setAuditEnforceOnExecute(Boolean.TRUE.equals(dto.getAuditEnforceOnExecute()));
        return merged;
    }

    private AIFeatureFlagsDTO toFeatureDto(StoredFeatureFlags features) {
        StoredFeatureFlags source = features != null ? features : yamlFeatureDefaults();
        AIFeatureFlagsDTO dto = new AIFeatureFlagsDTO();
        dto.setSqlGeneration(Boolean.TRUE.equals(source.getSqlGeneration()));
        dto.setSqlOptimization(Boolean.TRUE.equals(source.getSqlOptimization()));
        dto.setQueryAnalysis(Boolean.TRUE.equals(source.getQueryAnalysis()));
        dto.setChat(Boolean.TRUE.equals(source.getChat()));
        dto.setSqlAudit(Boolean.TRUE.equals(source.getSqlAudit()));
        dto.setErrorFix(Boolean.TRUE.equals(source.getErrorFix()));
        dto.setAutocomplete(Boolean.TRUE.equals(source.getAutocomplete()));
        dto.setInsights(Boolean.TRUE.equals(source.getInsights()));
        dto.setAuditEnforceOnExecute(Boolean.TRUE.equals(source.getAuditEnforceOnExecute()));
        return dto;
    }

    private void fillProviderDefaults(StoredProviderConfig target, StoredProviderConfig defaults) {
        if (StringUtils.isBlank(target.getBaseUrl())) {
            target.setBaseUrl(defaults.getBaseUrl());
        }
        if (StringUtils.isBlank(target.getModel())) {
            target.setModel(defaults.getModel());
        }
        if (target.getTemperature() == null) {
            target.setTemperature(defaults.getTemperature());
        }
        if (target.getMaxTokens() == null) {
            target.setMaxTokens(defaults.getMaxTokens());
        }
        if (target.getConnectTimeout() == null) {
            target.setConnectTimeout(defaults.getConnectTimeout());
        }
        if (target.getReadTimeout() == null) {
            target.setReadTimeout(defaults.getReadTimeout());
        }
        if (target.getWriteTimeout() == null) {
            target.setWriteTimeout(defaults.getWriteTimeout());
        }
        if (target.getRetryCount() == null) {
            target.setRetryCount(defaults.getRetryCount());
        }
        if (target.getEnableThinking() == null) {
            target.setEnableThinking(defaults.getEnableThinking());
        }
    }

    private StoredProviderConfig yamlDeepseekDefaults() {
        StoredProviderConfig c = new StoredProviderConfig();
        c.setApiKey(yamlDeepseekApiKey);
        c.setBaseUrl(yamlDeepseekBaseUrl);
        c.setModel(yamlDeepseekModel);
        c.setTemperature(yamlDeepseekTemperature);
        c.setMaxTokens(yamlDeepseekMaxTokens);
        c.setConnectTimeout(yamlDeepseekConnectTimeout);
        c.setReadTimeout(yamlDeepseekReadTimeout);
        c.setWriteTimeout(yamlDeepseekWriteTimeout);
        c.setRetryCount(yamlDeepseekRetryCount);
        return c;
    }

    private StoredProviderConfig yamlDoubaoDefaults() {
        StoredProviderConfig c = new StoredProviderConfig();
        c.setApiKey(yamlDoubaoApiKey);
        c.setBaseUrl(yamlDoubaoBaseUrl);
        c.setModel(yamlDoubaoModel);
        c.setTemperature(yamlDoubaoTemperature);
        c.setMaxTokens(yamlDoubaoMaxTokens);
        c.setConnectTimeout(yamlDoubaoConnectTimeout);
        c.setReadTimeout(yamlDoubaoReadTimeout);
        c.setWriteTimeout(yamlDoubaoWriteTimeout);
        c.setRetryCount(yamlDoubaoRetryCount);
        c.setEnableThinking(yamlDoubaoEnableThinking);
        return c;
    }

    private StoredProviderConfig mergeProvider(StoredProviderConfig current, AIModelProviderConfigDTO dto,
                                             StoredProviderConfig yamlDefaults) {
        StoredProviderConfig merged = new StoredProviderConfig();
        merged.setApiKey(resolveApiKey(current, dto));
        merged.setBaseUrl(StringUtils.defaultIfBlank(dto.getBaseUrl(), yamlDefaults.getBaseUrl()));
        merged.setModel(StringUtils.defaultIfBlank(dto.getModel(), yamlDefaults.getModel()));
        merged.setTemperature(dto.getTemperature() != null ? dto.getTemperature() : yamlDefaults.getTemperature());
        merged.setMaxTokens(dto.getMaxTokens() != null ? dto.getMaxTokens() : yamlDefaults.getMaxTokens());
        merged.setConnectTimeout(dto.getConnectTimeout() != null ? dto.getConnectTimeout() : yamlDefaults.getConnectTimeout());
        merged.setReadTimeout(dto.getReadTimeout() != null ? dto.getReadTimeout() : yamlDefaults.getReadTimeout());
        merged.setWriteTimeout(dto.getWriteTimeout() != null ? dto.getWriteTimeout() : yamlDefaults.getWriteTimeout());
        merged.setRetryCount(dto.getRetryCount() != null ? dto.getRetryCount() : yamlDefaults.getRetryCount());
        if (dto.getEnableThinking() != null) {
            merged.setEnableThinking(dto.getEnableThinking());
        } else if (current != null && current.getEnableThinking() != null) {
            merged.setEnableThinking(current.getEnableThinking());
        } else {
            merged.setEnableThinking(yamlDefaults.getEnableThinking());
        }
        return merged;
    }

    private String resolveApiKey(StoredProviderConfig current, AIModelProviderConfigDTO dto) {
        if (StringUtils.isNotBlank(dto.getApiKey())) {
            return dto.getApiKey().trim();
        }
        if (current != null && StringUtils.isNotBlank(current.getApiKey())) {
            return current.getApiKey();
        }
        return null;
    }

    private void saveStoredSettings(StoredAIModelSettings settings) {
        try {
            String json = objectMapper.writeValueAsString(settings);
            Optional<SystemSettings> optional = repository.findByConfigKey(CONFIG_KEY);
            SystemSettings row = optional.orElseGet(SystemSettings::new);
            row.setConfigKey(CONFIG_KEY);
            row.setConfigValue(json);
            row.setDescription("AI 配置（Provider、功能开关等）");
            repository.save(row);
        } catch (Exception e) {
            throw new IllegalStateException("保存 AI 大模型配置失败", e);
        }
    }

    private AIModelProviderConfigDTO toProviderDto(StoredProviderConfig config, boolean maskKey) {
        AIModelProviderConfigDTO dto = new AIModelProviderConfigDTO();
        boolean configured = config != null && StringUtils.isNotBlank(config.getApiKey());
        dto.setApiKeyConfigured(configured);
        dto.setApiKey(maskKey && configured ? "" : (config != null ? config.getApiKey() : ""));
        if (config != null) {
            dto.setBaseUrl(config.getBaseUrl());
            dto.setModel(config.getModel());
            dto.setTemperature(config.getTemperature());
            dto.setMaxTokens(config.getMaxTokens());
            dto.setConnectTimeout(config.getConnectTimeout());
            dto.setReadTimeout(config.getReadTimeout());
            dto.setWriteTimeout(config.getWriteTimeout());
            dto.setRetryCount(config.getRetryCount());
            dto.setEnableThinking(config.getEnableThinking());
        }
        return dto;
    }

    private AIModelProviderRuntimeConfig toRuntime(StoredProviderConfig config) {
        AIModelProviderRuntimeConfig runtime = new AIModelProviderRuntimeConfig();
        if (config == null) {
            return runtime;
        }
        runtime.setApiKey(config.getApiKey());
        runtime.setBaseUrl(config.getBaseUrl());
        runtime.setModel(config.getModel());
        if (config.getTemperature() != null) {
            runtime.setTemperature(config.getTemperature());
        }
        if (config.getMaxTokens() != null) {
            runtime.setMaxTokens(config.getMaxTokens());
        }
        if (config.getConnectTimeout() != null) {
            runtime.setConnectTimeout(config.getConnectTimeout());
        }
        if (config.getReadTimeout() != null) {
            runtime.setReadTimeout(config.getReadTimeout());
        }
        if (config.getWriteTimeout() != null) {
            runtime.setWriteTimeout(config.getWriteTimeout());
        }
        if (config.getRetryCount() != null) {
            runtime.setRetryCount(config.getRetryCount());
        }
        if (config.getEnableThinking() != null) {
            runtime.setEnableThinking(config.getEnableThinking());
        }
        return runtime;
    }

    @Data
    static class StoredAIModelSettings {
        private boolean enabled = true;
        private String defaultProvider = "deepseek";
        private StoredProviderConfig deepseek;
        private StoredProviderConfig doubao;
        private StoredFeatureFlags features;
    }

    @Data
    static class StoredFeatureFlags {
        private Boolean sqlGeneration;
        private Boolean sqlOptimization;
        private Boolean queryAnalysis;
        private Boolean chat;
        private Boolean sqlAudit;
        private Boolean errorFix;
        private Boolean autocomplete;
        private Boolean insights;
        private Boolean auditEnforceOnExecute;
    }

    @Data
    static class StoredProviderConfig {
        private String apiKey;
        private String baseUrl;
        private String model;
        private Double temperature;
        private Integer maxTokens;
        private Integer connectTimeout;
        private Integer readTimeout;
        private Integer writeTimeout;
        private Integer retryCount;
        private Boolean enableThinking;
    }

    public static class AIModelConfigChangedEvent {
    }
}
