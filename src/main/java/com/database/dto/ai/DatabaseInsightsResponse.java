package com.database.dto.ai;

import lombok.Data;

import java.util.List;

/**
 * 数据库洞察响应
 */
@Data
public class DatabaseInsightsResponse {
    private List<RelationshipInsight> relationships;
    private List<PatternInsight> patterns;
    private List<BusinessRuleInsight> businessRules;
    private DataQualityReport dataQuality;
    private List<String> aiInsights;
    
    @Data
    public static class RelationshipInsight {
        private String fromTable;
        private String toTable;
        private String type;
        private Double confidence;
        private String description;
    }
    
    @Data
    public static class PatternInsight {
        private String type;
        private String table;
        private String column;
        private String description;
    }
    
    @Data
    public static class BusinessRuleInsight {
        private String rule;
        private String table;
        private String column;
        private Double confidence;
        private String reason;
    }
    
    @Data
    public static class DataQualityReport {
        private Double overallScore;
        private List<DataQualityIssue> issues;
        private List<String> recommendations;
    }
    
    @Data
    public static class DataQualityIssue {
        private String table;
        private String column;
        private String issue;
        private String severity;
        private Integer count;
    }
}


