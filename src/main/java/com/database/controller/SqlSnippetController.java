package com.database.controller;

import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.model.SqlSnippet;
import com.database.service.SqlSnippetService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

// @AI-Begin Sn5Ct 20260625 Claude
/**
 * SQL 收藏/片段：CRUD、按 owner/shared 查询、参数渲染。所有登录角色可用。
 */
@RestController
@RequestMapping("/api/sql-snippets")
@RequiredArgsConstructor
public class SqlSnippetController {

    private final SqlSnippetService sqlSnippetService;

    @GetMapping
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<SqlSnippet>> listAccessible() {
        return Result.success(sqlSnippetService.listAccessible());
    }

    @GetMapping("/mine")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<SqlSnippet>> listMine() {
        return Result.success(sqlSnippetService.listMine());
    }

    @PostMapping
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<SqlSnippet> create(@RequestBody SqlSnippet snippet) {
        return Result.success(sqlSnippetService.create(snippet));
    }

    @PutMapping("/{id}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<SqlSnippet> update(@PathVariable Long id, @RequestBody SqlSnippet snippet) {
        return Result.success(sqlSnippetService.update(id, snippet));
    }

    @DeleteMapping("/{id}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<Void> delete(@PathVariable Long id) {
        sqlSnippetService.delete(id);
        return Result.success(null);
    }

    @PostMapping("/{id}/render")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<String> render(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> params) {
        return Result.success(sqlSnippetService.render(id, params));
    }
}
// @AI-End Sn5Ct 20260625 Claude
