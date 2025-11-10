package com.database.controller;

import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.dto.ConnectionDTO;
import com.database.dto.ConnectionTestResult;
import com.database.model.ConnectionConfig;
import com.database.service.ConnectionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.util.List;

@RestController
@RequestMapping("/api/connection")
@RequiredArgsConstructor
public class ConnectionController {
    
    private final ConnectionService connectionService;
    
    // 对象管理：所有角色都可以
    @PostMapping
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<ConnectionConfig> save(@Valid @RequestBody ConnectionDTO dto) {
        return Result.success(connectionService.save(dto));
    }
    
    @PutMapping("/{id}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<ConnectionConfig> update(@PathVariable Long id, @Valid @RequestBody ConnectionDTO dto) {
        return Result.success(connectionService.update(id, dto));
    }
    
    @DeleteMapping("/{id}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<Void> delete(@PathVariable Long id) {
        connectionService.delete(id);
        return Result.success(null);
    }
    
    @GetMapping("/{id}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<ConnectionConfig> findById(@PathVariable Long id) {
        return Result.success(connectionService.findById(id));
    }
    
    @GetMapping
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<ConnectionConfig>> findAll() {
        return Result.success(connectionService.findAll());
    }
    
    @PostMapping("/test")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<ConnectionTestResult> testConnection(@Valid @RequestBody ConnectionDTO dto) {
        ConnectionTestResult result = connectionService.testConnection(dto);
        if (result.isSuccess()) {
            return Result.success(result);
        } else {
            return Result.error(result.getMessage());
        }
    }
}

