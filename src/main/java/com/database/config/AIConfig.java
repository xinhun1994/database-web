package com.database.config;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * AI功能配置类
 */
@Configuration
@Getter
public class AIConfig {
    
    /**
     * AI功能总开关
     * 当设置为false时，所有AI功能将被禁用
     */
    @Value("${ai.enabled:true}")
    private boolean enabled;

    @Value("${ai.default-provider:doubao}")
    private String defaultProvider;

    @Value("${ai.features.sql-generation:true}")
    private boolean sqlGenerationFeatureEnabled;
    
    @Value("${ai.features.sql-optimization:true}")
    private boolean sqlOptimizationFeatureEnabled;
    
    @Value("${ai.features.query-analysis:true}")
    private boolean queryAnalysisFeatureEnabled;
    
    @Value("${ai.features.chat:true}")
    private boolean chatFeatureEnabled;
    
    @Value("${ai.features.sql-audit:true}")
    private boolean sqlAuditFeatureEnabled;
    
    @Value("${ai.features.autocomplete:true}")
    private boolean autocompleteFeatureEnabled;
    
    @Value("${ai.features.insights:true}")
    private boolean insightsFeatureEnabled;
    
    /**
     * 检查AI功能是否启用
     * @return true表示启用，false表示禁用
     */
    public boolean isEnabled() {
        return enabled;
    }
    
    public boolean isSqlGenerationEnabled() {
        return enabled && sqlGenerationFeatureEnabled;
    }
    
    public boolean isSqlOptimizationEnabled() {
        return enabled && sqlOptimizationFeatureEnabled;
    }
    
    public boolean isQueryAnalysisEnabled() {
        return enabled && queryAnalysisFeatureEnabled;
    }
    
    public boolean isChatEnabled() {
        return enabled && chatFeatureEnabled;
    }
    
    public boolean isSqlAuditEnabled() {
        return enabled && sqlAuditFeatureEnabled;
    }
    
    public boolean isAutocompleteEnabled() {
        return enabled && autocompleteFeatureEnabled;
    }
    
    public boolean isInsightsEnabled() {
        return enabled && insightsFeatureEnabled;
    }
    
    public Map<String, Boolean> getFeatureStatuses() {
        Map<String, Boolean> statuses = new HashMap<>();
        statuses.put("sqlGeneration", isSqlGenerationEnabled());
        statuses.put("sqlOptimization", isSqlOptimizationEnabled());
        statuses.put("queryAnalysis", isQueryAnalysisEnabled());
        statuses.put("chat", isChatEnabled());
        statuses.put("sqlAudit", isSqlAuditEnabled());
        statuses.put("autocomplete", isAutocompleteEnabled());
        statuses.put("insights", isInsightsEnabled());
        return Collections.unmodifiableMap(statuses);
    }
}


