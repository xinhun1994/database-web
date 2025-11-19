package com.database.dto.ai;

import lombok.Data;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;

/**
 * SQL优化请求
 */
@Data
public class SQLOptimizationRequest {
    @NotNull(message = "连接ID不能为空")
    private Long connectionId;
    
    @NotBlank(message = "SQL语句不能为空")
    private String sql;
    
    /**
     * 是否包含执行计划分析
     */
    private Boolean includeExecutionPlan = true;
}

