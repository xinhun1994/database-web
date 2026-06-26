package com.database.controller;

import com.database.annotation.RequireRole;
import com.database.common.PageResult;
import com.database.common.Result;
import com.database.dto.ai.AIUsageSummary;
import com.database.model.AIRequestLog;
import com.database.service.ai.AIObservabilityService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

// @AI-Begin Ao5Ct 20260625 Claude
/**
 * AI 用量可观测面板（仅 ADMIN）：用量/成本/限流命中聚合。
 */
@RestController
@RequestMapping("/api/ai/observability")
@RequiredArgsConstructor
@RequireRole({"ADMIN"})
public class AIObservabilityController {

    private final AIObservabilityService aiObservabilityService;

    @GetMapping("/summary")
    public Result<AIUsageSummary> summary() {
        return Result.success(aiObservabilityService.summary());
    }

    @GetMapping("/logs")
    public Result<PageResult<AIRequestLog>> logs(
            @RequestParam(defaultValue = "1") int current,
            @RequestParam(defaultValue = "20") int size) {
        return Result.success(aiObservabilityService.logs(current, size));
    }
}
// @AI-End Ao5Ct 20260625 Claude
