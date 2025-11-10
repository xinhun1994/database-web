package com.database.controller;

import com.database.annotation.RequireRole;
import com.database.common.PageResult;
import com.database.common.Result;
import com.database.dto.QueryDTO;
import com.database.dto.UpdateDTO;
import com.database.service.QueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.util.Map;

@RestController
@RequestMapping("/api/query")
@RequiredArgsConstructor
public class QueryController {
    
    private final QueryService queryService;
    
    // 执行查询：管理员、执行角色、查询角色都可以
    @PostMapping("/execute")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<PageResult<Map<String, Object>>> executeQuery(@Valid @RequestBody QueryDTO dto) {
        return Result.success(queryService.executeQuery(dto));
    }
    
    // 执行更新：只有管理员和执行角色可以
    @PostMapping("/update")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<Integer> executeUpdate(@Valid @RequestBody QueryDTO dto) {
        return Result.success(queryService.executeUpdate(dto));
    }
    
    // 更新记录：只有管理员和执行角色可以
    @PostMapping("/update-record")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<Void> updateRecord(@Valid @RequestBody UpdateDTO dto) {
        queryService.updateRecord(dto);
        return Result.success(null);
    }
    
    @PostMapping("/{connectionId}/autocommit")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<Void> setAutoCommit(@PathVariable Long connectionId, @RequestParam Boolean autoCommit) {
        queryService.setAutoCommit(connectionId, autoCommit);
        return Result.success(null);
    }
    
    @PostMapping("/{connectionId}/commit")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<Void> commit(@PathVariable Long connectionId) {
        queryService.commit(connectionId);
        return Result.success(null);
    }
    
    @PostMapping("/{connectionId}/rollback")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<Void> rollback(@PathVariable Long connectionId) {
        queryService.rollback(connectionId);
        return Result.success(null);
    }
}

