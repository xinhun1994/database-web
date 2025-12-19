package com.database.service;

import com.database.dto.StatisticsQueryRequest;

/**
 * 统计查询服务接口
 * 支持多数据源、多线程、流式返回
 */
public interface StatisticsQueryService {
    
    /**
     * 执行统计查询（流式返回）
     * @param request 查询请求
     * @param onResult 结果回调函数
     * @param onError 错误回调函数
     * @param onComplete 完成回调函数
     */
    void executeQueryStream(
        StatisticsQueryRequest request,
        java.util.function.Consumer<com.database.dto.StatisticsQueryResult> onResult,
        java.util.function.Consumer<Throwable> onError,
        Runnable onComplete
    );
}

