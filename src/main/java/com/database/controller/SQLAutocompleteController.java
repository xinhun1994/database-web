package com.database.controller;

import com.database.annotation.AIEndpoint;
import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.config.AIConfig;
import com.database.dto.ai.SQLAutocompleteRequest;
import com.database.dto.ai.SQLAutocompleteResponse;
import com.database.service.ai.SQLAutocompleteService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;

/**
 * SQL智能补全Controller
 */
@RestController
@RequestMapping("/api/ai/sql")
@RequiredArgsConstructor
@Slf4j
@RequireRole({"ADMIN", "EXECUTE", "QUERY"})
public class SQLAutocompleteController {
    
    private final SQLAutocompleteService sqlAutocompleteService;
    private final AIConfig aiConfig;
    
    @PostMapping("/autocomplete")
    @AIEndpoint("SQL_AUTOCOMPLETE")
    public Result<SQLAutocompleteResponse> autocomplete(@Valid @RequestBody SQLAutocompleteRequest request) {
        if (!aiConfig.isAutocompleteEnabled()) {
            log.warn("SQL智能补全功能已禁用，拒绝请求");
            return Result.error("AI补全已禁用，请联系管理员");
        }
        
        log.debug("收到SQL补全请求: connectionId={}, position=({}, {})",
                request.getConnectionId(),
                request.getPosition().getLine(),
                request.getPosition().getColumn());
        SQLAutocompleteResponse response = sqlAutocompleteService.getSuggestions(request);
        return Result.success(response);
    }
}


