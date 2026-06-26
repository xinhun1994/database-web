package com.database.dto.ai;

import lombok.Data;

import java.util.LinkedHashMap;
import java.util.Map;

// @AI-Begin Ao2Dt 20260625 Claude
/**
 * AI 用量可观测汇总：总量、今日量、平均耗时、Token 合计，以及按类型/提供商分布。
 */
@Data
public class AIUsageSummary {
    private long totalRequests;
    private long todayRequests;
    private Double avgResponseTimeMs;
    private long totalTokens;
    private Map<String, Long> byRequestType = new LinkedHashMap<>();
    private Map<String, Long> byProvider = new LinkedHashMap<>();
}
// @AI-End Ao2Dt 20260625 Claude
