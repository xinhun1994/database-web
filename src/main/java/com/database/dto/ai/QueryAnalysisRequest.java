package com.database.dto.ai;

import lombok.Data;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import java.util.List;

/**
 * 查询结果分析请求
 */
@Data
public class QueryAnalysisRequest {
    @NotNull(message = "连接ID不能为空")
    private Long connectionId;
    
    @NotBlank(message = "SQL语句不能为空")
    private String sql;
    
    /**
     * 查询结果数据
     */
    private ResultData resultData;
    
    /**
     * 分析类型列表：STATISTICS, ANOMALY_DETECTION, VISUALIZATION, INSIGHTS
     */
    private List<String> analysisTypes;
    
    /**
     * 查询结果数据
     */
    @Data
    public static class ResultData {
        /**
         * 列名列表
         */
        private List<String> columns;
        
        /**
         * 数据行（每行是一个对象数组）
         */
        private List<List<Object>> rows;
        
        /**
         * 行数
         */
        private Integer rowCount;
    }
}

