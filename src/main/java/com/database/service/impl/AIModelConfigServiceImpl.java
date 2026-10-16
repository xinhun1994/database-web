package com.database.service.impl;

import com.database.dto.AIModelProviderConfigDTO;
import com.database.dto.AIModelProviderEntryDTO;
import com.database.dto.AIModelSettingsDTO;
import com.database.dto.AIModelListModelsRequestDTO;
import com.database.dto.AIModelOptionDTO;
import com.database.dto.AIModelTestRequestDTO;
import com.database.dto.AIFeatureFlagsDTO;
import com.database.dto.ai.LLMRequest;
import com.database.dto.ai.LLMResponse;
import com.database.dto.ai.Message;
import com.database.enums.AIModelProviderType;
import com.database.exception.AiServiceException;
import com.database.model.SystemSettings;
import com.database.model.ai.AIModelProviderEntry;
import com.database.model.ai.AIModelProviderRuntimeConfig;
import com.database.repository.SystemSettingsRepository;
import com.database.service.AIModelConfigService;
import com.database.service.ai.OpenAICompatibleModelsApi;
import com.database.service.ai.impl.OpenAICompatibleProvider;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class AIModelConfigServiceImpl implements AIModelConfigService {

    static final String CONFIG_KEY = "ai.model.settings";

    // @AI-Begin F7gH4 20260929 Claude Code
    /** Provider 条目 id 允许的字符集：条目 id 会出现在日志与用量统计中，需限制为安全字符 */
    private static final Pattern PROVIDER_ID_PATTERN = Pattern.compile("[A-Za-z0-9_-]{1,64}");
    // @AI-End F7gH4 20260929 Claude Code

    private final SystemSettingsRepository repository;
    private final ObjectMapper objectMapper;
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
    // @AI-Begin Af2aG 20261015 Claude Code
    @Value("${ai.features.agent:true}")
    private boolean yamlAgent;
    // @AI-End Af2aG 20261015 Claude Code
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

    // @AI-Begin U4vW8 20260929 Claude Code
    /** 条目运行期视图缓存，与 cachedSettings 同生共死（先写 entries 再写 settings，读侧才不会看到半成品） */
    private volatile List<AIModelProviderEntry> cachedEntries;
    // @AI-End U4vW8 20260929 Claude Code

    @Override
    public AIModelSettingsDTO getSettingsForAdmin() {
        StoredAIModelSettings stored = loadEffectiveSettings();
        AIModelSettingsDTO dto = new AIModelSettingsDTO();
        dto.setEnabled(stored.isEnabled());
        dto.setDefaultProvider(stored.getDefaultProvider());
        // @AI-Begin n7Vx9 20260929 Claude Code
        dto.setProviders(toProviderDtos(stored.getProviders()));
        // @AI-End n7Vx9 20260929 Claude Code
        dto.setFeatures(toFeatureDto(stored.getFeatures()));
        return dto;
    }

    @Override
    @Transactional
    public void updateSettings(AIModelSettingsDTO dto) {
        // @AI-Begin k4Rt3 20260929 Claude Code
        StoredAIModelSettings current = loadEffectiveSettings();
        StoredAIModelSettings next = new StoredAIModelSettings();
        next.setEnabled(Boolean.TRUE.equals(dto.getEnabled()));
        List<StoredProviderConfig> merged = dto.getProviders() == null
                ? copyProviders(current)
                : mergeProviders(current, dto.getProviders());
        if (next.isEnabled() && merged.isEmpty()) {
            throw AiServiceException.badRequest("启用 AI 功能时至少需要一条模型配置");
        }
        next.setProviders(merged);
        next.setDefaultProvider(resolveDefaultProvider(dto.getDefaultProvider(), merged));
        next.setFeatures(mergeFeatures(dto.getFeatures()));
        saveStoredSettings(next);
        cachedEntries = buildEntries(next);
        cachedSettings = next;
        eventPublisher.publishEvent(new AIModelConfigChangedEvent());
        log.info("AI 大模型配置已更新: enabled={}, defaultProvider={}, providers={}",
                next.isEnabled(), next.getDefaultProvider(), merged.size());
        // @AI-End k4Rt3 20260929 Claude Code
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

    // @AI-Begin Af3aG 20261015 Claude Code
    @Override
    public boolean isAgentEnabled() {
        return isEnabled() && flag(loadEffectiveSettings().getFeatures(), StoredFeatureFlags::getAgent);
    }
    // @AI-End Af3aG 20261015 Claude Code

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

    // @AI-Begin y9Hc5 20260929 Claude Code
    @Override
    public List<AIModelProviderEntry> listProviderEntries() {
        loadEffectiveSettings();
        List<AIModelProviderEntry> entries = cachedEntries;
        return entries != null ? entries : Collections.emptyList();
    }

    /**
     * 按条目 id 查找条目。未知 id 返回空 —— 旧实现会把任何未知名字静默当作 deepseek，
     * 这是「接入任意 OpenAI 端点」必须消除的行为。
     */
    Optional<AIModelProviderEntry> findEntry(String providerId) {
        if (StringUtils.isBlank(providerId)) {
            return Optional.empty();
        }
        return listProviderEntries().stream()
                .filter(entry -> providerId.equalsIgnoreCase(entry.getId()))
                .findFirst();
    }
    // @AI-End y9Hc5 20260929 Claude Code

    @Override
    public void testProvider(AIModelTestRequestDTO request) {
        // @AI-Begin d6Zq1 20260929 Claude Code
        String id = StringUtils.trimToEmpty(request.getProvider());
        AIModelProviderEntry saved = findEntry(id).orElse(null);
        AIModelProviderType type = request.getType() != null ? request.getType()
                : (saved != null ? saved.getType() : AIModelProviderType.GENERIC);
        AIModelProviderRuntimeConfig base = saved != null ? saved.getConfig() : null;
        AIModelProviderRuntimeConfig runtime = new AIModelProviderRuntimeConfig();
        runtime.setApiKey(firstNonBlank(request.getApiKey(), base == null ? null : base.getApiKey()));
        runtime.setBaseUrl(firstNonBlank(request.getBaseUrl(), base == null ? null : base.getBaseUrl()));
        runtime.setModel(firstNonBlank(request.getModel(), base == null ? null : base.getModel()));
        if (base != null) {
            runtime.setTemperature(base.getTemperature());
            runtime.setMaxTokens(base.getMaxTokens());
            runtime.setConnectTimeout(base.getConnectTimeout());
            runtime.setReadTimeout(base.getReadTimeout());
            runtime.setWriteTimeout(base.getWriteTimeout());
            runtime.setRetryCount(base.getRetryCount());
            runtime.setEnableThinking(base.isEnableThinking());
        }
        String name = saved != null ? saved.getName() : StringUtils.defaultIfBlank(id, type.getDisplayName());
        OpenAICompatibleProvider provider = new OpenAICompatibleProvider(id, name, type, runtime, objectMapper);
        if (!provider.isAvailable()) {
            throw AiServiceException.providerUnavailable("Provider 未配置完整或 API Key 无效: " + id);
        }
        try {
            LLMRequest probe = new LLMRequest();
            probe.setMessages(Collections.singletonList(new Message("user", "回复 OK")));
            probe.setMaxTokens(10);
            probe.setTemperature(0.0);
            LLMResponse response = provider.chat(probe);
            if (response == null || StringUtils.isBlank(response.getContent())) {
                throw AiServiceException.providerUnavailable("Provider 测试失败：未收到有效响应");
            }
        } catch (AiServiceException e) {
            throw e;
        } catch (Exception e) {
            throw AiServiceException.providerUnavailable("Provider 测试失败: " + e.getMessage(), e);
        }
        // @AI-End d6Zq1 20260929 Claude Code
    }

    @Override
    public List<AIModelOptionDTO> listModels(AIModelListModelsRequestDTO request) {
        // @AI-Begin g8Tn4 20260929 Claude Code
        // 直接走静态 API：未保存的条目也能拉模型列表（请求内联值优先，其次已保存值）
        AIModelProviderEntry saved = findEntry(request.getProvider()).orElse(null);
        AIModelProviderRuntimeConfig base = saved != null ? saved.getConfig() : null;
        String apiKey = firstNonBlank(request.getApiKey(), base == null ? null : base.getApiKey());
        String baseUrl = firstNonBlank(request.getBaseUrl(), base == null ? null : base.getBaseUrl());
        return OpenAICompatibleModelsApi.fetchModels(baseUrl, apiKey, objectMapper);
        // @AI-End g8Tn4 20260929 Claude Code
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
            // @AI-Begin p5Lb7 20260929 Claude Code
            StoredAIModelSettings loaded = loadFromDbOrYaml();
            cachedEntries = buildEntries(loaded);
            cachedSettings = loaded;
            return loaded;
            // @AI-End p5Lb7 20260929 Claude Code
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
        // @AI-Begin v2Ks9 20260929 Claude Code
        stored.setProviders(new ArrayList<>(Arrays.asList(
                toStoredEntry("deepseek", "DeepSeek", AIModelProviderType.DEEPSEEK, yamlDeepseekDefaults()),
                toStoredEntry("doubao", "豆包 (Doubao)", AIModelProviderType.DOUBAO, yamlDoubaoDefaults()))));
        // @AI-End v2Ks9 20260929 Claude Code
        stored.setFeatures(yamlFeatureDefaults());
        return stored;
    }

    private StoredFeatureFlags yamlFeatureDefaults() {
        StoredFeatureFlags f = new StoredFeatureFlags();
        f.setSqlGeneration(yamlSqlGeneration);
        f.setSqlOptimization(yamlSqlOptimization);
        f.setQueryAnalysis(yamlQueryAnalysis);
        f.setChat(yamlChat);
        // @AI-Begin Af5aG 20261015 Claude Code
        f.setAgent(yamlAgent);
        // @AI-End Af5aG 20261015 Claude Code
        f.setSqlAudit(yamlSqlAudit);
        f.setErrorFix(yamlErrorFix);
        f.setAutocomplete(yamlAutocomplete);
        f.setInsights(yamlInsights);
        f.setAuditEnforceOnExecute(yamlAuditEnforceOnExecute);
        return f;
    }

    private StoredAIModelSettings mergeWithYamlDefaults(StoredAIModelSettings stored) {
        // @AI-Begin f4Xm6 20260929 Claude Code
        migrateLegacyProviders(stored);
        if (stored.getProviders() == null) {
            // 只有「完全没有 providers 字段」才按 yml 播种（全新部署）；
            // 显式的空数组代表用户删光了条目，不能复活。
            stored.setProviders(buildFromYamlOnly().getProviders());
        }
        for (int i = 0; i < stored.getProviders().size(); i++) {
            StoredProviderConfig entry = stored.getProviders().get(i);
            if (entry == null) {
                continue;
            }
            if (StringUtils.isBlank(entry.getId())) {
                entry.setId("provider_" + (i + 1));
            }
            fillProviderDefaults(entry, yamlDefaultsFor(entry.getId()));
        }
        if (StringUtils.isBlank(stored.getDefaultProvider())) {
            stored.setDefaultProvider(yamlDefaultProvider);
        }
        if (!containsId(stored.getProviders(), stored.getDefaultProvider()) && !stored.getProviders().isEmpty()) {
            stored.setDefaultProvider(stored.getProviders().get(0).getId());
        }
        // @AI-End f4Xm6 20260929 Claude Code
        if (stored.getFeatures() == null) {
            stored.setFeatures(yamlFeatureDefaults());
        } else {
            fillFeatureDefaults(stored.getFeatures(), yamlFeatureDefaults());
        }
        return stored;
    }

    // @AI-Begin j9Rw2 20260929 Claude Code
    /**
     * 旧版配置（两个固定字段 deepseek / doubao）迁移为条目列表。
     * 条目 id 直接沿用旧 provider 名，因此 defaultProvider 无需任何翻译。
     */
    private void migrateLegacyProviders(StoredAIModelSettings stored) {
        if (stored.getProviders() != null) {
            return;
        }
        List<StoredProviderConfig> migrated = new ArrayList<>();
        if (stored.getDeepseek() != null) {
            migrated.add(toStoredEntry(stored.getDeepseek(), "deepseek", "DeepSeek", AIModelProviderType.DEEPSEEK));
        }
        if (stored.getDoubao() != null) {
            migrated.add(toStoredEntry(stored.getDoubao(), "doubao", "豆包 (Doubao)", AIModelProviderType.DOUBAO));
        }
        if (!migrated.isEmpty()) {
            stored.setProviders(migrated);
            log.info("检测到旧版 AI 配置，已迁移为通用 Provider 条目: {}", migrated.stream()
                    .map(StoredProviderConfig::getId).collect(Collectors.toList()));
        }
    }
    // @AI-End j9Rw2 20260929 Claude Code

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
        // @AI-Begin Af6aG 20261015 Claude Code
        if (target.getAgent() == null) {
            target.setAgent(defaults.getAgent());
        }
        // @AI-End Af6aG 20261015 Claude Code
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
        // @AI-Begin Af7aG 20261015 Claude Code
        merged.setAgent(Boolean.TRUE.equals(dto.getAgent()));
        // @AI-End Af7aG 20261015 Claude Code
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
        // @AI-Begin Af8aG 20261015 Claude Code
        dto.setAgent(Boolean.TRUE.equals(source.getAgent()));
        // @AI-End Af8aG 20261015 Claude Code
        dto.setSqlAudit(Boolean.TRUE.equals(source.getSqlAudit()));
        dto.setErrorFix(Boolean.TRUE.equals(source.getErrorFix()));
        dto.setAutocomplete(Boolean.TRUE.equals(source.getAutocomplete()));
        dto.setInsights(Boolean.TRUE.equals(source.getInsights()));
        dto.setAuditEnforceOnExecute(Boolean.TRUE.equals(source.getAuditEnforceOnExecute()));
        return dto;
    }

    private void fillProviderDefaults(StoredProviderConfig target, StoredProviderConfig defaults) {
        // @AI-Begin r7Bv5 20260929 Claude Code
        if (StringUtils.isBlank(target.getType())) {
            target.setType(AIModelProviderType.GENERIC.getCode());
        }
        if (StringUtils.isBlank(target.getName())) {
            target.setName(defaultNameFor(target.getId(), AIModelProviderType.fromCode(target.getType())));
        }
        // @AI-End r7Bv5 20260929 Claude Code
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

    // @AI-Begin a3Nq8 20260929 Claude Code
    /** 用户新增条目的默认参数（yml 只能播种两个内置条目，无法表达任意条目） */
    private StoredProviderConfig yamlGenericDefaults() {
        StoredProviderConfig c = new StoredProviderConfig();
        c.setTemperature(0.3);
        c.setMaxTokens(2000);
        c.setConnectTimeout(10000);
        c.setReadTimeout(120000);
        c.setWriteTimeout(30000);
        c.setRetryCount(2);
        return c;
    }

    private StoredProviderConfig yamlDefaultsFor(String id) {
        if ("doubao".equalsIgnoreCase(id)) {
            return yamlDoubaoDefaults();
        }
        if ("deepseek".equalsIgnoreCase(id)) {
            return yamlDeepseekDefaults();
        }
        return yamlGenericDefaults();
    }

    private String defaultNameFor(String id, AIModelProviderType type) {
        if ("deepseek".equalsIgnoreCase(id)) {
            return "DeepSeek";
        }
        if ("doubao".equalsIgnoreCase(id)) {
            return "豆包 (Doubao)";
        }
        return type.getDisplayName();
    }

    private StoredProviderConfig toStoredEntry(String id, String name, AIModelProviderType type,
                                              StoredProviderConfig config) {
        config.setId(id);
        config.setName(name);
        config.setType(type.getCode());
        return config;
    }

    private StoredProviderConfig toStoredEntry(StoredProviderConfig config, String id, String name,
                                              AIModelProviderType type) {
        return toStoredEntry(id, name, type, config);
    }

    private String generateProviderId() {
        return "p_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    private String firstNonBlank(String primary, String secondary) {
        if (StringUtils.isNotBlank(primary)) {
            return primary.trim();
        }
        return StringUtils.isNotBlank(secondary) ? secondary : null;
    }

    private boolean containsId(List<StoredProviderConfig> providers, String id) {
        if (providers == null || StringUtils.isBlank(id)) {
            return false;
        }
        for (StoredProviderConfig provider : providers) {
            if (provider != null && id.equalsIgnoreCase(provider.getId())) {
                return true;
            }
        }
        return false;
    }
    // @AI-End a3Nq8 20260929 Claude Code

    // @AI-Begin u5Yd3 20260929 Claude Code
    /** 把页面提交的条目列表合并进存储形态：保留未修改条目的已存密钥，校验 id 合法性 */
    private List<StoredProviderConfig> mergeProviders(StoredAIModelSettings current,
                                                     List<AIModelProviderEntryDTO> dtos) {
        Map<String, StoredProviderConfig> existing = existingById(current);
        List<StoredProviderConfig> merged = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (AIModelProviderEntryDTO dto : dtos) {
            if (dto == null) {
                continue;
            }
            String id = StringUtils.trimToEmpty(dto.getId());
            if (StringUtils.isBlank(id)) {
                id = generateProviderId();
            }
            if (!PROVIDER_ID_PATTERN.matcher(id).matches()) {
                throw AiServiceException.badRequest("Provider 标识不合法: " + id);
            }
            if (!seen.add(id.toLowerCase(Locale.ROOT))) {
                throw AiServiceException.badRequest("Provider 标识重复: " + id);
            }
            AIModelProviderType type = dto.getType() != null ? dto.getType() : AIModelProviderType.GENERIC;
            merged.add(mergeProvider(existing.get(id.toLowerCase(Locale.ROOT)), dto, id, type));
        }
        return merged;
    }

    private Map<String, StoredProviderConfig> existingById(StoredAIModelSettings current) {
        if (current == null || current.getProviders() == null) {
            return Collections.emptyMap();
        }
        return current.getProviders().stream()
                .filter(provider -> provider != null && StringUtils.isNotBlank(provider.getId()))
                .collect(Collectors.toMap(provider -> provider.getId().toLowerCase(Locale.ROOT),
                        provider -> provider, (first, second) -> first));
    }

    private List<StoredProviderConfig> copyProviders(StoredAIModelSettings current) {
        return current.getProviders() == null
                ? new ArrayList<>()
                : new ArrayList<>(current.getProviders());
    }

    /** 默认项必须指向存在的条目；否则退到 yml 默认项，再退到第一条 */
    private String resolveDefaultProvider(String requested, List<StoredProviderConfig> providers) {
        for (String candidate : Arrays.asList(requested, yamlDefaultProvider)) {
            if (StringUtils.isNotBlank(candidate) && containsId(providers, candidate)) {
                return candidate;
            }
        }
        return providers.isEmpty() ? StringUtils.trimToEmpty(requested) : providers.get(0).getId();
    }
    // @AI-End u5Yd3 20260929 Claude Code

    private StoredProviderConfig mergeProvider(StoredProviderConfig current, AIModelProviderEntryDTO dto,
                                             String id, AIModelProviderType type) {
        // @AI-Begin x8Ck1 20260929 Claude Code
        StoredProviderConfig defaults = yamlDefaultsFor(id);
        StoredProviderConfig base = current != null ? current : new StoredProviderConfig();
        StoredProviderConfig merged = new StoredProviderConfig();
        merged.setId(id);
        merged.setName(StringUtils.defaultIfBlank(dto.getName(), defaultNameFor(id, type)));
        merged.setType(type.getCode());
        merged.setApiKey(resolveApiKey(current, dto));
        // 优先沿用已保存值，其次 yml 默认值：用户新增条目没有 yml 默认值可依
        merged.setBaseUrl(firstNonBlank(dto.getBaseUrl(), base.getBaseUrl()));
        merged.setModel(firstNonBlank(dto.getModel(), base.getModel()));
        merged.setTemperature(dto.getTemperature() != null ? dto.getTemperature() : base.getTemperature());
        merged.setMaxTokens(dto.getMaxTokens() != null ? dto.getMaxTokens() : base.getMaxTokens());
        merged.setConnectTimeout(dto.getConnectTimeout() != null ? dto.getConnectTimeout() : base.getConnectTimeout());
        merged.setReadTimeout(dto.getReadTimeout() != null ? dto.getReadTimeout() : base.getReadTimeout());
        merged.setWriteTimeout(dto.getWriteTimeout() != null ? dto.getWriteTimeout() : base.getWriteTimeout());
        merged.setRetryCount(dto.getRetryCount() != null ? dto.getRetryCount() : base.getRetryCount());
        merged.setEnableThinking(dto.getEnableThinking() != null ? dto.getEnableThinking() : base.getEnableThinking());
        fillMissingFromDefaults(merged, defaults);
        return merged;
        // @AI-End x8Ck1 20260929 Claude Code
    }

    // @AI-Begin B6cD1 20260929 Claude Code
    /** 兜底填充：条目既没提交、也没有已保存值时才用 yml 默认值 */
    private void fillMissingFromDefaults(StoredProviderConfig target, StoredProviderConfig defaults) {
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
    // @AI-End B6cD1 20260929 Claude Code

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

    private List<AIModelProviderEntryDTO> toProviderDtos(List<StoredProviderConfig> providers) {
        // @AI-Begin A7bC3 20260929 Claude Code
        List<AIModelProviderEntryDTO> dtos = new ArrayList<>();
        if (providers == null) {
            return dtos;
        }
        for (StoredProviderConfig provider : providers) {
            if (provider != null) {
                dtos.add(toProviderDto(provider));
            }
        }
        return dtos;
    }

    private AIModelProviderEntryDTO toProviderDto(StoredProviderConfig config) {
        AIModelProviderEntryDTO dto = new AIModelProviderEntryDTO();
        dto.setId(config.getId());
        dto.setName(config.getName());
        dto.setType(AIModelProviderType.fromCode(config.getType()));
        boolean configured = StringUtils.isNotBlank(config.getApiKey());
        dto.setApiKeyConfigured(configured);
        // API Key 永不回显：页面留空即表示不修改
        dto.setApiKey("");
        dto.setBaseUrl(config.getBaseUrl());
        dto.setModel(config.getModel());
        dto.setTemperature(config.getTemperature());
        dto.setMaxTokens(config.getMaxTokens());
        dto.setConnectTimeout(config.getConnectTimeout());
        dto.setReadTimeout(config.getReadTimeout());
        dto.setWriteTimeout(config.getWriteTimeout());
        dto.setRetryCount(config.getRetryCount());
        dto.setEnableThinking(config.getEnableThinking());
        return dto;
    }

    /** 构建条目运行期视图（配置已合并完默认值、方言已解析） */
    private List<AIModelProviderEntry> buildEntries(StoredAIModelSettings stored) {
        if (stored.getProviders() == null) {
            return Collections.emptyList();
        }
        List<AIModelProviderEntry> entries = new ArrayList<>(stored.getProviders().size());
        for (StoredProviderConfig source : stored.getProviders()) {
            if (source == null || StringUtils.isBlank(source.getId())) {
                continue;
            }
            AIModelProviderEntry entry = new AIModelProviderEntry();
            entry.setId(source.getId());
            entry.setName(StringUtils.defaultIfBlank(source.getName(), source.getId()));
            entry.setType(AIModelProviderType.fromCode(source.getType()));
            entry.setConfig(toRuntime(source));
            entries.add(entry);
        }
        return Collections.unmodifiableList(entries);
    }
    // @AI-End A7bC3 20260929 Claude Code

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
    // @AI-Begin J8kL2 20260929 Claude Code
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    // @AI-End J8kL2 20260929 Claude Code
    static class StoredAIModelSettings {
        private boolean enabled = true;
        private String defaultProvider = "deepseek";
        // @AI-Begin J8kL2 20260929 Claude Code
        /** Provider 条目列表；为 null 表示「无 providers 字段」（全新部署或仅含旧版字段） */
        private List<StoredProviderConfig> providers;
        // @AI-End J8kL2 20260929 Claude Code
        /** 旧版字段：仅用于读取迁移，不再写回 */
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
        // @AI-Begin Af4aG 20261015 Claude Code
        private Boolean agent;
        // @AI-End Af4aG 20261015 Claude Code
        private Boolean sqlAudit;
        private Boolean errorFix;
        private Boolean autocomplete;
        private Boolean insights;
        private Boolean auditEnforceOnExecute;
    }

    @Data
    // @AI-Begin M9nP5 20260929 Claude Code
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    // @AI-End M9nP5 20260929 Claude Code
    static class StoredProviderConfig {
        // @AI-Begin M9nP5 20260929 Claude Code
        private String id;
        private String name;
        /** 协议方言 code，见 AIModelProviderType */
        private String type;
        // @AI-End M9nP5 20260929 Claude Code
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
