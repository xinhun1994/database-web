package com.database.service.ai;

import com.database.dto.ai.DatabaseInsightsRequest;
import com.database.dto.ai.DatabaseInsightsResponse;

import java.util.function.Consumer;

/**
 * 数据库洞察服务
 */
public interface DatabaseInsightsService {
    
    /**
     * 生成数据库结构/数据洞察
     */
    DatabaseInsightsResponse generateInsights(DatabaseInsightsRequest request);
    
    /**
     * 流式生成数据库洞察
     * @param request 请求参数
     * @param onProgress 进度回调，发送进度信息
     * @param onComplete 完成回调，发送最终结果
     * @param onError 错误回调
     */
    void generateInsightsStream(
        DatabaseInsightsRequest request,
        Consumer<String> onProgress,
        Consumer<DatabaseInsightsResponse> onComplete,
        Consumer<Exception> onError
    );
}


