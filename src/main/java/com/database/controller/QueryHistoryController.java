package com.database.controller;

import com.database.annotation.RequireRole;
import com.database.common.PageResult;
import com.database.common.Result;
import com.database.dto.history.ClearQueryHistoryRequest;
import com.database.model.QueryHistory;
import com.database.service.QueryHistoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/query-history")
@RequiredArgsConstructor
public class QueryHistoryController {
    
    private final QueryHistoryService historyService;
    
    // 执行记录：所有角色都可以查看
    @GetMapping
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<PageResult<QueryHistory>> findAll(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long connectionId,
            @RequestParam(defaultValue = "1") Integer current,
            @RequestParam(defaultValue = "20") Integer size) {
        // 如果有搜索关键词，使用搜索方法
        if (keyword != null && !keyword.trim().isEmpty()) {
            return Result.success(historyService.search(keyword.trim(), connectionId, current, size));
        }
        // 如果指定了连接ID，查询该连接的记录
        if (connectionId != null) {
            return Result.success(historyService.findByConnectionId(connectionId, current, size));
        }
        // 否则查询所有记录
        return Result.success(historyService.findAll(current, size));
    }
    
    @GetMapping("/connection/{connectionId}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<PageResult<QueryHistory>> findByConnectionId(
            @PathVariable Long connectionId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") Integer current,
            @RequestParam(defaultValue = "20") Integer size) {
        // 如果有搜索关键词，使用搜索方法
        if (keyword != null && !keyword.trim().isEmpty()) {
            return Result.success(historyService.search(keyword.trim(), connectionId, current, size));
        }
        // 否则查询该连接的所有记录
        return Result.success(historyService.findByConnectionId(connectionId, current, size));
    }
    
    @GetMapping("/{id}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<QueryHistory> findById(@PathVariable Long id) {
        return Result.success(historyService.findById(id));
    }
    
    @DeleteMapping("/{id}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<Void> deleteById(@PathVariable Long id) {
        historyService.deleteById(id);
        return Result.success(null);
    }
    
    @PostMapping("/clear")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<Integer> clearHistory(@RequestBody ClearQueryHistoryRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("清除参数不能为空");
        }
        int deleted = historyService.clearHistory(request.getStartTime(), request.getEndTime(), request.getDeleteAll());
        return Result.success(deleted);
    }
}

