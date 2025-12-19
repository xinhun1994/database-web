package com.database.controller;

import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.dto.SystemSettingsDTO;
import com.database.service.SystemSettingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;

@RestController
@RequestMapping("/api/settings")
@RequiredArgsConstructor
public class SystemSettingsController {
    
    private final SystemSettingsService systemSettingsService;
    
    /**
     * 获取系统设置
     */
    @GetMapping
    @RequireRole({"ADMIN"})
    public Result<SystemSettingsDTO> getSettings() {
        return Result.success(systemSettingsService.getSettings());
    }
    
    /**
     * 更新系统设置
     */
    @PutMapping
    @RequireRole({"ADMIN"})
    public Result<Void> updateSettings(@Valid @RequestBody SystemSettingsDTO dto) {
        systemSettingsService.updateSettings(dto);
        return Result.success(null);
    }
}

