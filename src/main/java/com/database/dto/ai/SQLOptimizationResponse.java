package com.database.dto.ai;

import lombok.Data;
import java.util.List;

/**
 * SQL优化响应
 */
@Data
public class SQLOptimizationResponse {
    /**
     * 优化建议列表
     */
    private List<OptimizationSuggestion> optimizationSuggestions;
    
    /**
     * 执行计划分析（文本描述）
     */
    private String executionPlanAnalysis;
    
    /**
     * 性能评估
     */
    private EstimatedPerformance estimatedPerformance;
    
    /**
     * 原始SQL
     */
    private String originalSql;
    
    /**
     * 优化后的SQL（如果有）
     */
    private String optimizedSql;
    
    /**
     * 性能评估
     */
    @Data
    public static class EstimatedPerformance {
        private String currentCost;
        private String optimizedCost;
        private String improvement;
    }
}

