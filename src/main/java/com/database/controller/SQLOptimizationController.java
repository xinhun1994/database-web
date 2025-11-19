package com.database.controller;

import com.database.common.Result;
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
public class SQLOptimizationController {
    
    private final SQLOptimizationService sqlOptimizationService;
    
    /**
     * SQL优化建议
     */
    @PostMapping("/optimize")
    public Result<SQLOptimizationResponse> optimizeSQL(@Valid @RequestBody SQLOptimizationRequest request) {
        log.info("收到SQL优化请求: connectionId={}, sql={}", request.getConnectionId(), request.getSql());
        SQLOptimizationResponse response = sqlOptimizationService.optimizeSQL(request);
        return Result.success(response);
    }
}

