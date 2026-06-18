package com.database.controller;

import com.database.annotation.AIEndpoint;
import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.config.AIConfig;
import com.database.dto.ai.SQLGenerationRequest;
import com.database.dto.ai.SQLGenerationResponse;
import com.database.service.ai.SQLGenerationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;

/**
 * SQL生成功能Controller
 */
@RestController
@RequestMapping("/api/ai/sql")
@RequiredArgsConstructor
@Slf4j
@RequireRole({"ADMIN", "EXECUTE", "QUERY"})
public class SQLGenerationController {

    private final SQLGenerationService sqlGenerationService;
    private final AIConfig aiConfig;

    @PostMapping("/generate")
    @AIEndpoint("SQL_GENERATION")
    public Result<SQLGenerationResponse> generate(@Valid @RequestBody SQLGenerationRequest request) {
        if (!aiConfig.isSqlGenerationEnabled()) {
            log.warn("SQL生成功能已禁用，拒绝请求");
            return Result.error("AI SQL生成已禁用，请联系管理员");
        }

        log.info("收到SQL生成请求: connectionId={}, requirement={}", request.getConnectionId(), request.getRequirement());
        SQLGenerationResponse response = sqlGenerationService.generateSQL(request);
        return Result.success(response);
    }
}

