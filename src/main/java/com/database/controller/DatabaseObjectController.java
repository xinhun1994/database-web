package com.database.controller;

import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.service.DatabaseObjectService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/object")
@RequiredArgsConstructor
public class DatabaseObjectController {
    
    private final DatabaseObjectService objectService;
    
    // 对象管理：所有角色都可以
    @GetMapping("/{connectionId}/tables")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<Map<String, Object>>> getTables(@PathVariable Long connectionId, 
            @RequestParam(required = false) String schema) {
        try {
            return Result.success(objectService.getTables(connectionId, schema));
        } catch (RuntimeException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error("获取表列表失败: " + e.getMessage());
        }
    }
    
    @GetMapping("/{connectionId}/views")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<Map<String, Object>>> getViews(@PathVariable Long connectionId, 
            @RequestParam(required = false) String schema) {
        try {
            return Result.success(objectService.getViews(connectionId, schema));
        } catch (RuntimeException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error("获取视图列表失败: " + e.getMessage());
        }
    }
    
    @GetMapping("/{connectionId}/indexes")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<Map<String, Object>>> getIndexes(@PathVariable Long connectionId, 
            @RequestParam(required = false) String schema,
            @RequestParam(required = false) String tableName) {
        return Result.success(objectService.getIndexes(connectionId, schema, tableName));
    }
    
    @GetMapping("/{connectionId}/synonyms")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<Map<String, Object>>> getSynonyms(@PathVariable Long connectionId, 
            @RequestParam(required = false) String schema) {
        return Result.success(objectService.getSynonyms(connectionId, schema));
    }
    
    @GetMapping("/{connectionId}/procedures")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<Map<String, Object>>> getProcedures(@PathVariable Long connectionId, 
            @RequestParam(required = false) String schema) {
        return Result.success(objectService.getProcedures(connectionId, schema));
    }
    
    @GetMapping("/{connectionId}/triggers")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<Map<String, Object>>> getTriggers(@PathVariable Long connectionId, 
            @RequestParam(required = false) String schema,
            @RequestParam(required = false) String tableName) {
        return Result.success(objectService.getTriggers(connectionId, schema, tableName));
    }
    
    @GetMapping("/{connectionId}/table-structure")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<Map<String, Object>> getTableStructure(@PathVariable Long connectionId, 
            @RequestParam(required = false) String schema,
            @RequestParam String tableName) {
        return Result.success(objectService.getTableStructure(connectionId, schema, tableName));
    }
    
    @GetMapping("/{connectionId}/ddl")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<String> getDdl(@PathVariable Long connectionId,
            @RequestParam(required = false) String schema,
            @RequestParam String objectType,
            @RequestParam String objectName) {
        return Result.success(objectService.generateDdl(connectionId, schema, objectType, objectName));
    }
    
    @GetMapping("/{connectionId}/schemas")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<String>> getSchemas(@PathVariable Long connectionId) {
        return Result.success(objectService.getSchemas(connectionId));
    }
}

