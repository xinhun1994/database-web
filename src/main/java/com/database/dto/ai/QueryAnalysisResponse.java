package com.database.dto.ai;

import lombok.Data;
import java.util.List;
import java.util.Map;

/**
 * 查询结果分析响应
 */
@Data
public class QueryAnalysisResponse {
    /**
     * 统计信息
     */
    private Statistics statistics;
    
    /**
     * 异常检测结果
     */
    private List<Anomaly> anomalies;
    
    /**
     * 可视化建议
     */
    private List<VisualizationSuggestion> visualizationSuggestions;
    
    /**
     * 数据洞察
     */
    private List<String> insights;
    
    /**
     * 统计信息
     */
    @Data
    public static class Statistics {
        private Integer totalRows;
        private Map<String, NumericColumnStats> numericColumns;
        private Map<String, CategoricalColumnStats> categoricalColumns;
        
        @Data
        public static class NumericColumnStats {
            private Double mean;
            private Double median;
            private Double min;
            private Double max;
            private Double stdDev;
        }
        
        @Data
        public static class CategoricalColumnStats {
            private Integer uniqueCount;
            private List<TopValue> topValues;
            
            @Data
            public static class TopValue {
                private Object value;
                private Integer count;
            }
        }
    }
    
    /**
     * 异常
     */
    @Data
    public static class Anomaly {
        private String type; // OUTLIER, MISSING, DUPLICATE
        private String column;
        private Integer rowIndex;
        private Object value;
        private String description;
    }
    
    /**
     * 可视化建议
     */
    @Data
    public static class VisualizationSuggestion {
        private String type; // LINE_CHART, BAR_CHART, PIE_CHART, SCATTER_PLOT
        private String title;
        private String description;
        private String xAxis;
        private String yAxis;
        private String category;
    }
}

