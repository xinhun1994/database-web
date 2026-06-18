package com.database.controller;

import com.database.annotation.AIEndpoint;
import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.config.AIConfig;
import com.database.dto.ai.SQLOptimizationRequest;
import com.database.dto.ai.SQLOptimizationResponse;
import com.database.service.ai.SQLOptimizationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;

/**
 * SQL优化Controller
 */
@RestController
@RequestMapping("/api/ai/sql")
@RequiredArgsConstructor
@Slf4j
@RequireRole({"ADMIN", "EXECUTE"})
public class SQLOptimizationController {
    
    private final SQLOptimizationService sqlOptimizationService;
    private final AIConfig aiConfig;
    
    @PostMapping("/optimize")
    @AIEndpoint("SQL_OPTIMIZATION")
    public Result<SQLOptimizationResponse> optimizeSQL(@Valid @RequestBody SQLOptimizationRequest request) {
        if (!aiConfig.isSqlOptimizationEnabled()) {
            log.warn("SQL优化功能已禁用，拒绝请求");
            return Result.error("AI SQL优化已禁用，请联系管理员");
        }
        
        log.info("收到SQL优化请求: connectionId={}, sql={}", request.getConnectionId(), request.getSql());
        SQLOptimizationResponse response = sqlOptimizationService.optimizeSQL(request);
        return Result.success(response);
    }
}

