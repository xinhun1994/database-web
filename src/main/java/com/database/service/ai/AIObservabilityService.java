package com.database.service.ai;

import com.database.common.PageResult;
import com.database.dto.ai.AIUsageSummary;
import com.database.model.AIRequestLog;

// @AI-Begin Ao3Sv 20260625 Claude
/**
 * AI 用量可观测：聚合 AIRequestLog 为运营面板数据（仅 ADMIN）。
 */
public interface AIObservabilityService {

    AIUsageSummary summary();

    PageResult<AIRequestLog> logs(int current, int size);
}
// @AI-End Ao3Sv 20260625 Claude
