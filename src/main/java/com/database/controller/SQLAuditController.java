package com.database.controller;

import com.database.annotation.AIEndpoint;
import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.config.AIConfig;
import com.database.dto.ai.SQLAuditRequest;
import com.database.dto.ai.SQLAuditResponse;
import com.database.service.ai.SQLAuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;

/**
 * SQL安全审计Controller
 */
@RestController
@RequestMapping("/api/ai/sql")
@RequiredArgsConstructor
@Slf4j
@RequireRole({"ADMIN", "EXECUTE"})
public class SQLAuditController {
    
    private final SQLAuditService sqlAuditService;
    private final AIConfig aiConfig;
    
    @PostMapping("/audit")
    @AIEndpoint("SQL_AUDIT")
    public Result<SQLAuditResponse> audit(@Valid @RequestBody SQLAuditRequest request) {
        if (!aiConfig.isSqlAuditEnabled()) {
            log.warn("SQL审计功能已禁用，拒绝请求");
            return Result.error("SQL审计功能已禁用，请联系管理员");
        }
        
        log.info("收到SQL审计请求: connectionId={}, userRole={}", request.getConnectionId(), request.getUserRole());
        SQLAuditResponse response = sqlAuditService.audit(request);
        return Result.success(response);
    }
}


