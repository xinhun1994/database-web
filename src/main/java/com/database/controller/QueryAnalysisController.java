package com.database.controller;

import com.database.common.Result;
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
public class QueryAnalysisController {
    
    private final QueryAnalysisService queryAnalysisService;
    
    /**
     * 查询结果分析
     */
    @PostMapping("/analyze")
    public Result<QueryAnalysisResponse> analyzeQueryResult(@Valid @RequestBody QueryAnalysisRequest request) {
        log.info("收到查询结果分析请求: connectionId={}, rowCount={}", 
            request.getConnectionId(), 
            request.getResultData() != null ? request.getResultData().getRowCount() : 0);
        QueryAnalysisResponse response = queryAnalysisService.analyzeQueryResult(request);
        return Result.success(response);
    }
}

