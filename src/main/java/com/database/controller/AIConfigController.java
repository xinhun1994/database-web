package com.database.controller;

import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.config.AIConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * AI配置Controller
 * 提供AI功能状态查询接口
 */
@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
@Slf4j
@RequireRole({"ADMIN", "EXECUTE", "QUERY"})
public class AIConfigController {
    
    private final AIConfig aiConfig;
    
    @GetMapping("/status")
    public Result<Map<String, Object>> getAIStatus() {
        return Result.success(aiConfig.getExtendedStatus());
    }
}

