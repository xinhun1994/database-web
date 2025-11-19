package com.database.service.ai;

import com.database.dto.ai.SQLOptimizationRequest;
import com.database.dto.ai.SQLOptimizationResponse;

/**
 * SQL优化服务接口
 */
public interface SQLOptimizationService {
    /**
     * 分析SQL并提供优化建议
     */
    SQLOptimizationResponse optimizeSQL(SQLOptimizationRequest request);
}

