package com.database.dto.ai;

import lombok.Data;

import javax.validation.constraints.NotNull;
import java.util.List;

/**
 * 数据库洞察请求
 */
@Data
public class DatabaseInsightsRequest {
    @NotNull(message = "连接ID不能为空")
    private Long connectionId;
    
    /**
     * 要执行的分析类型列表：RELATIONSHIPS、PATTERNS、BUSINESS_RULES、DATA_QUALITY
     */
    private List<String> analysisTypes;
    
    /**
     * 可选的目标表（仅分析子集）
     */
    private List<String> targetTables;
}


