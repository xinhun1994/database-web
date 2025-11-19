package com.database.service.ai;

import com.database.dto.ai.QueryAnalysisRequest;
import com.database.dto.ai.QueryAnalysisResponse;

/**
 * 查询结果分析服务接口
 */
public interface QueryAnalysisService {
    /**
     * 分析查询结果
     */
    QueryAnalysisResponse analyzeQueryResult(QueryAnalysisRequest request);
}

