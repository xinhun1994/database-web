package com.database.controller;

import com.database.annotation.AIEndpoint;
import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.dto.ai.*;
import com.database.service.ai.CopilotService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;

// @AI-Begin Cp3Ct 20260625 Claude
/**
 * AI Copilot 统一入口：编辑器内联的优化/审计/补全/纠错聚合门面。
 * 治理（限流/日志）经 @AIEndpoint 由既有切面统一处理。
 */
@RestController
@RequestMapping("/api/ai/copilot")
@RequiredArgsConstructor
@RequireRole({"ADMIN", "EXECUTE"})
public class CopilotController {

    private final CopilotService copilotService;

    @PostMapping("/optimize")
    @AIEndpoint("SQL_OPTIMIZATION")
    public Result<SQLOptimizationResponse> optimize(@Valid @RequestBody SQLOptimizationRequest request) {
        return Result.success(copilotService.optimize(request));
    }

    @PostMapping("/audit")
    @AIEndpoint("SQL_AUDIT")
    public Result<SQLAuditResponse> audit(@Valid @RequestBody SQLAuditRequest request) {
        return Result.success(copilotService.audit(request));
    }

    @PostMapping("/autocomplete")
    @AIEndpoint("SQL_AUTOCOMPLETE")
    public Result<SQLAutocompleteResponse> autocomplete(@Valid @RequestBody SQLAutocompleteRequest request) {
        return Result.success(copilotService.autocomplete(request));
    }

    @PostMapping("/fix")
    @AIEndpoint("SQL_ERROR_FIX")
    public Result<SQLErrorFixResponse> fix(@Valid @RequestBody SQLErrorFixRequest request) {
        return Result.success(copilotService.fix(request));
    }
}
// @AI-End Cp3Ct 20260625 Claude
