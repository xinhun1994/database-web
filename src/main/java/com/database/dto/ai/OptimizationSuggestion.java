package com.database.dto.ai;

import lombok.Data;

/**
 * SQL优化建议
 */
@Data
public class OptimizationSuggestion {
    /**
     * 建议类型：PERFORMANCE, INDEX, SECURITY, BEST_PRACTICE
     */
    private String type;
    
    /**
     * 严重程度：HIGH, MEDIUM, LOW
     */
    private String severity;
    
    /**
     * 建议标题
     */
    private String title;
    
    /**
     * 建议描述
     */
    private String description;
    
    /**
     * 建议的SQL（如果有）
     */
    private String suggestedSql;
    
    /**
     * 建议的索引（如果有）
     */
    private String suggestedIndex;
    
    /**
     * 影响说明
     */
    private String impact;
    
    /**
     * 问题位置（如：WHERE子句、JOIN条件等）
     */
    private String location;
}

