package com.database.controller;

import com.database.annotation.AIEndpoint;
import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.config.AIConfig;
import com.database.dto.ai.QueryAnalysisRequest;
import com.database.dto.ai.QueryAnalysisResponse;
import com.database.service.ai.QueryAnalysisService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;

/**
 * 查询结果分析Controller
 */
@RestController
@RequestMapping("/api/ai/query")
@RequiredArgsConstructor
@Slf4j
@RequireRole({"ADMIN", "EXECUTE", "QUERY"})
public class QueryAnalysisController {
    
    private final QueryAnalysisService queryAnalysisService;
    private final AIConfig aiConfig;
    
    @PostMapping("/analyze")
    @AIEndpoint("QUERY_ANALYSIS")
    public Result<QueryAnalysisResponse> analyzeQueryResult(@Valid @RequestBody QueryAnalysisRequest request) {
        if (!aiConfig.isQueryAnalysisEnabled()) {
            log.warn("查询结果分析功能已禁用，拒绝请求");
            return Result.error("查询结果分析功能已禁用，请联系管理员");
        }
        
        log.info("收到查询结果分析请求: connectionId={}, rowCount={}", 
            request.getConnectionId(), 
            request.getResultData() != null ? request.getResultData().getRowCount() : 0);
        QueryAnalysisResponse response = queryAnalysisService.analyzeQueryResult(request);
        return Result.success(response);
    }
}

