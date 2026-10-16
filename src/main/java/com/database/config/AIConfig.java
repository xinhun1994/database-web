package com.database.config;

import com.database.service.AIModelConfigService;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * AI功能配置类（总开关、Provider、功能开关均来自系统设置页，yml 为默认值）
 */
@Configuration
@Getter
public class AIConfig {

    private final AIModelConfigService aiModelConfigService;

    public AIConfig(AIModelConfigService aiModelConfigService) {
        this.aiModelConfigService = aiModelConfigService;
    }

    @Value("${ai.insights.max-tables-without-selection:10}")
    private int insightsMaxTablesWithoutSelection;

    @Value("${ai.limits.enable-rate-limiting:false}")
    private boolean rateLimitingEnabled;

    @Value("${ai.limits.max-requests-per-minute:60}")
    private int maxRequestsPerMinute;

    @Value("${ai.limits.max-requests-per-day:1000}")
    private int maxRequestsPerDay;

    @Value("${ai.cache.enabled:true}")
    private boolean cacheEnabled;

    @Value("${ai.cache.ttl:3600}")
    private int cacheTtlSeconds;

    @Value("${ai.cache.max-size:1000}")
    private int cacheMaxSize;
    
    public boolean isEnabled() {
        return aiModelConfigService.isEnabled();
    }

    public String getDefaultProvider() {
        return aiModelConfigService.getDefaultProvider();
    }
    
    public boolean isSqlGenerationEnabled() {
        return aiModelConfigService.isSqlGenerationEnabled();
    }
    
    public boolean isSqlOptimizationEnabled() {
        return aiModelConfigService.isSqlOptimizationEnabled();
    }
    
    public boolean isQueryAnalysisEnabled() {
        return aiModelConfigService.isQueryAnalysisEnabled();
    }
    
    public boolean isChatEnabled() {
        return aiModelConfigService.isChatEnabled();
    }

    // @AI-Begin Af0bG 20261015 Claude Code
    public boolean isAgentEnabled() {
        return aiModelConfigService.isAgentEnabled();
    }
    // @AI-End Af0bG 20261015 Claude Code
    
    public boolean isSqlAuditEnabled() {
        return aiModelConfigService.isSqlAuditEnabled();
    }

    public boolean isErrorFixEnabled() {
        return aiModelConfigService.isErrorFixEnabled();
    }
    
    public boolean isAutocompleteEnabled() {
        return aiModelConfigService.isAutocompleteEnabled();
    }
    
    public boolean isInsightsEnabled() {
        return aiModelConfigService.isInsightsEnabled();
    }

    public boolean isAuditEnforceOnExecute() {
        return aiModelConfigService.isAuditEnforceOnExecute();
    }
    
    public Map<String, Boolean> getFeatureStatuses() {
        Map<String, Boolean> statuses = new HashMap<>();
        statuses.put("sqlGeneration", isSqlGenerationEnabled());
        statuses.put("sqlOptimization", isSqlOptimizationEnabled());
        statuses.put("queryAnalysis", isQueryAnalysisEnabled());
        statuses.put("chat", isChatEnabled());
        // @AI-Begin Af1bG 20261015 Claude Code
        statuses.put("agent", isAgentEnabled());
        // @AI-End Af1bG 20261015 Claude Code
        statuses.put("sqlAudit", isSqlAuditEnabled());
        statuses.put("errorFix", isErrorFixEnabled());
        statuses.put("autocomplete", isAutocompleteEnabled());
        statuses.put("insights", isInsightsEnabled());
        return Collections.unmodifiableMap(statuses);
    }

    public Map<String, Object> getExtendedStatus() {
        Map<String, Object> status = new HashMap<>();
        status.put("enabled", isEnabled());
        status.put("features", getFeatureStatuses());
        status.put("defaultProvider", getDefaultProvider());
        status.put("auditEnforceOnExecute", isAuditEnforceOnExecute());
        status.put("insightsMaxTablesWithoutSelection", insightsMaxTablesWithoutSelection);
        return status;
    }
}
