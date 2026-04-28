package com.database.controller;

import com.database.common.Result;
import com.database.config.AIConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

/**
 * AI配置Controller
 * 提供AI功能状态查询接口
 */
@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
@Slf4j
public class AIConfigController {
    
    private final AIConfig aiConfig;
    
    /**
     * 获取AI功能状态
     * @return AI功能是否启用
     */
    @GetMapping("/status")
    public Result<Map<String, Object>> getAIStatus() {
        Map<String, Object> status = new HashMap<>();
        status.put("enabled", aiConfig.isEnabled());
        status.put("features", aiConfig.getFeatureStatuses());
        status.put("defaultProvider", aiConfig.getDefaultProvider());
        return Result.success(status);
    }
}


