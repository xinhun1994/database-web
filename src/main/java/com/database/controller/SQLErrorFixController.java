package com.database.controller;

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
public class SQLErrorFixController {

    private final SQLErrorFixService sqlErrorFixService;
    private final AIConfig aiConfig;

    /**
     * 分析SQL错误并提供修复方案
     */
    @PostMapping("/error-fix")
    public Result<SQLErrorFixResponse> fixSQLError(@Valid @RequestBody SQLErrorFixRequest request) {
        if (!aiConfig.isEnabled()) {
            log.warn("AI功能已禁用，拒绝请求");
            return Result.error("AI功能已禁用，请联系管理员");
        }

        log.info("收到SQL错误修复请求: connectionId={}, sql={}", request.getConnectionId(), request.getSql());
        SQLErrorFixResponse response = sqlErrorFixService.analyzeAndFix(request);
        return Result.success(response);
    }
}
