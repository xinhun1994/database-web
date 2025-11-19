package com.database.controller;

import com.database.common.Result;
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
public class SQLAutocompleteController {
    
    private final SQLAutocompleteService sqlAutocompleteService;
    
    @PostMapping("/autocomplete")
    public Result<SQLAutocompleteResponse> autocomplete(@Valid @RequestBody SQLAutocompleteRequest request) {
        log.debug("收到SQL补全请求: connectionId={}, position=({}, {})",
                request.getConnectionId(),
                request.getPosition().getLine(),
                request.getPosition().getColumn());
        SQLAutocompleteResponse response = sqlAutocompleteService.getSuggestions(request);
        return Result.success(response);
    }
}


