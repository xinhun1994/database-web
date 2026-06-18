package com.database.controller;

import com.database.annotation.AIEndpoint;
import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.config.AIConfig;
import com.database.dto.ai.SQLErrorFixRequest;
import com.database.dto.ai.SQLErrorFixResponse;
import com.database.service.ai.SQLErrorFixService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;

/**
 * SQL错误分析与修复Controller
 */
@RestController
@RequestMapping("/api/ai/sql")
@RequiredArgsConstructor
@Slf4j
@RequireRole({"ADMIN", "EXECUTE", "QUERY"})
public class SQLErrorFixController {

    private final SQLErrorFixService sqlErrorFixService;
    private final AIConfig aiConfig;

    @PostMapping("/error-fix")
    @AIEndpoint("SQL_ERROR_FIX")
    public Result<SQLErrorFixResponse> fixSQLError(@Valid @RequestBody SQLErrorFixRequest request) {
        if (!aiConfig.isErrorFixEnabled()) {
            log.warn("SQL错误修复功能已禁用，拒绝请求");
            return Result.error("AI SQL错误修复已禁用，请联系管理员");
        }

        log.info("收到SQL错误修复请求: connectionId={}, sql={}", request.getConnectionId(), request.getSql());
        SQLErrorFixResponse response = sqlErrorFixService.analyzeAndFix(request);
        return Result.success(response);
    }
}
