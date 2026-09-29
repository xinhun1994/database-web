package com.database.controller;

import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.dto.AIModelSettingsDTO;
import com.database.dto.AIModelTestRequestDTO;
import com.database.dto.AIModelListModelsRequestDTO;
import com.database.dto.AIModelOptionDTO;
import com.database.service.AIModelConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/settings/ai-model")
@RequiredArgsConstructor
@RequireRole({"ADMIN"})
public class AIModelSettingsController {

    private final AIModelConfigService aiModelConfigService;

    @GetMapping
    public Result<AIModelSettingsDTO> getSettings() {
        return Result.success(aiModelConfigService.getSettingsForAdmin());
    }

    @PutMapping
    public Result<Void> updateSettings(@Valid @RequestBody AIModelSettingsDTO dto) {
        aiModelConfigService.updateSettings(dto);
        return Result.success(null);
    }

    @PostMapping("/test")
    public Result<Map<String, String>> testProvider(@Valid @RequestBody AIModelTestRequestDTO request) {
        // @AI-Begin f6Yn2 20260929 Claude Code
        aiModelConfigService.testProvider(request);
        // @AI-End f6Yn2 20260929 Claude Code
        Map<String, String> data = new HashMap<>();
        data.put("message", "连接测试成功");
        return Result.success(data);
    }

    @PostMapping("/models")
    public Result<List<AIModelOptionDTO>> listModels(@Valid @RequestBody AIModelListModelsRequestDTO request) {
        return Result.success(aiModelConfigService.listModels(request));
    }
}
