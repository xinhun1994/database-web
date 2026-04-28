package com.database.service.ai;

import com.database.dto.ai.SQLErrorFixRequest;
import com.database.dto.ai.SQLErrorFixResponse;

/**
 * SQL错误分析与修复服务接口
 */
public interface SQLErrorFixService {
    /**
     * 分析SQL错误并提供修复方案
     * @param request 请求参数（包含SQL、错误信息、数据库类型等）
     * @return 修复方案
     */
    SQLErrorFixResponse analyzeAndFix(SQLErrorFixRequest request);
}
