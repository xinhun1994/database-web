package com.database.controller;

import com.database.annotation.Audited;
import com.database.annotation.RequireResourceAccess;
import com.database.annotation.RequireRole;
import com.database.common.PageResult;
import com.database.common.Result;
// @AI-Begin N2vT6 20261204 Claude Code
import com.database.dto.DeleteRecordsDTO;
// @AI-End N2vT6 20261204 Claude Code
import com.database.dto.ExportDTO;
import com.database.dto.GuardResult;
import com.database.dto.QueryDTO;
import com.database.dto.UpdateDTO;
import com.database.service.ExportService;
import com.database.service.QueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletResponse;
import javax.validation.Valid;
import java.util.Map;

@RestController
@RequestMapping("/api/query")
@RequiredArgsConstructor
public class QueryController {
    
    private final QueryService queryService;
    private final ExportService exportService;
    
    // 执行查询：管理员、执行角色、查询角色都可以
    @PostMapping("/execute")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    // @AI-Begin Az4Ct 20260625 Claude
    @RequireResourceAccess(permission = "READ")
    // @AI-End Az4Ct 20260625 Claude
    // @AI-Begin Rq1Xx 20260626 Claude
    @Audited(action = "READ_SQL")
    // @AI-End Rq1Xx 20260626 Claude
    public Result<PageResult<Map<String, Object>>> executeQuery(@Valid @RequestBody QueryDTO dto) {
        return Result.success(queryService.executeQuery(dto));
    }

    // 执行更新：只有管理员和执行角色可以
    @PostMapping("/update")
    @RequireRole({"ADMIN", "EXECUTE"})
    // @AI-Begin Au9Ct 20260625 Claude
    @Audited(action = "WRITE_SQL")
    // @AI-End Au9Ct 20260625 Claude
    // @AI-Begin Az5Ct 20260625 Claude
    @RequireResourceAccess(permission = "WRITE")
    // @AI-End Az5Ct 20260625 Claude
    public Result<Integer> executeUpdate(@Valid @RequestBody QueryDTO dto) {
        return Result.success(queryService.executeUpdate(dto));
    }

    // @AI-Begin Qc1Ep 20260625 Claude
    // 执行前安全预检：返回是否拦截/需确认/命中规则/预估影响行数
    @PostMapping("/inspect")
    @RequireRole({"ADMIN", "EXECUTE"})
    // @AI-Begin Az6Ct 20260625 Claude
    @RequireResourceAccess(permission = "READ")
    // @AI-End Az6Ct 20260625 Claude
    public Result<GuardResult> inspect(@Valid @RequestBody QueryDTO dto) {
        return Result.success(queryService.inspect(dto));
    }
    // @AI-End Qc1Ep 20260625 Claude

    // 更新记录：只有管理员和执行角色可以
    @PostMapping("/update-record")
    @RequireRole({"ADMIN", "EXECUTE"})
    // @AI-Begin Az7Ct 20260625 Claude
    @RequireResourceAccess(permission = "WRITE")
    // @AI-End Az7Ct 20260625 Claude
    // @AI-Begin Rq2Xx 20260626 Claude
    @Audited(action = "WRITE_SQL")
    // @AI-End Rq2Xx 20260626 Claude
    public Result<Void> updateRecord(@Valid @RequestBody UpdateDTO dto) {
        queryService.updateRecord(dto);
        return Result.success(null);
    }

    // @AI-Begin F9wY3 20261204 Claude Code
    // 按 ROWID 删除选中行：只有管理员和执行角色可以
    @PostMapping("/delete-records")
    @RequireRole({"ADMIN", "EXECUTE"})
    @RequireResourceAccess(permission = "WRITE")
    @Audited(action = "WRITE_SQL")
    public Result<Integer> deleteRecords(@Valid @RequestBody DeleteRecordsDTO dto) {
        return Result.success(queryService.deleteRecords(dto));
    }
    // @AI-End F9wY3 20261204 Claude Code

    @PostMapping("/{connectionId}/autocommit")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    // @AI-Begin Az8Ct 20260625 Claude
    @RequireResourceAccess(permission = "WRITE")
    // @AI-End Az8Ct 20260625 Claude
    public Result<Void> setAutoCommit(@PathVariable Long connectionId, @RequestParam Boolean autoCommit,
            // @AI-Begin T1lD4 20261016 Claude Code
            // 页签会话 id（可选）：携带后只作用于该页签的独立物理连接，不持久化到连接配置
            @RequestParam(required = false) String sessionId) {
        queryService.setAutoCommit(connectionId, autoCommit, sessionId);
        // @AI-End T1lD4 20261016 Claude Code
        return Result.success(null);
    }

    @PostMapping("/{connectionId}/commit")
    @RequireRole({"ADMIN", "EXECUTE"})
    // @AI-Begin Az9Ct 20260625 Claude
    @RequireResourceAccess(permission = "WRITE")
    // @AI-End Az9Ct 20260625 Claude
    public Result<Void> commit(@PathVariable Long connectionId,
            // @AI-Begin U2mE5 20261016 Claude Code
            @RequestParam(required = false) String sessionId) {
        queryService.commit(connectionId, sessionId);
        // @AI-End U2mE5 20261016 Claude Code
        return Result.success(null);
    }

    @PostMapping("/{connectionId}/rollback")
    @RequireRole({"ADMIN", "EXECUTE"})
    // @AI-Begin Ba1Ct 20260625 Claude
    @RequireResourceAccess(permission = "WRITE")
    // @AI-End Ba1Ct 20260625 Claude
    public Result<Void> rollback(@PathVariable Long connectionId,
            // @AI-Begin V3nF6 20261016 Claude Code
            @RequestParam(required = false) String sessionId) {
        queryService.rollback(connectionId, sessionId);
        // @AI-End V3nF6 20261016 Claude Code
        return Result.success(null);
    }

    // 导出查询结果
    @PostMapping("/export")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    // @AI-Begin Ab1Ct 20260625 Claude
    @Audited(action = "EXPORT")
    // @AI-End Ab1Ct 20260625 Claude
    // @AI-Begin Ba2Ct 20260625 Claude
    @RequireResourceAccess(permission = "READ")
    // @AI-End Ba2Ct 20260625 Claude
    public void export(@Valid @RequestBody ExportDTO dto, HttpServletResponse response) {
        QueryDTO queryDTO = new QueryDTO();
        queryDTO.setConnectionId(dto.getConnectionId());
        queryDTO.setSql(dto.getSql());
        // @AI-Begin W4oG7 20261016 Claude Code
        // 透传页签会话 id：导出与该页签的查询/未提交更改处于同一事务上下文
        queryDTO.setSessionId(dto.getSessionId());
        // @AI-End W4oG7 20261016 Claude Code
        
        String format = dto.getFormat().toUpperCase();
        String exportScope = dto.getExportScope() != null ? dto.getExportScope().toUpperCase() : "ALL";
        Integer current = dto.getCurrent();
        Integer size = dto.getSize();
        Integer batchSize = dto.getBatchSize() != null ? dto.getBatchSize() : 10000;
        
        switch (format) {
            case "INSERT":
                exportService.exportAsInsertSql(queryDTO, dto.getTableName(), 
                    dto.getPrimaryKeys(), response, exportScope, current, size, batchSize);
                break;
            case "UPDATE":
                exportService.exportAsUpdateSql(queryDTO, dto.getTableName(), 
                    dto.getPrimaryKeys(), response, exportScope, current, size, batchSize);
                break;
            case "EXCEL":
                exportService.exportAsExcel(queryDTO, response, exportScope, current, size, batchSize);
                break;
            case "JSON":
                exportService.exportAsJson(queryDTO, response, exportScope, current, size, batchSize);
                break;
            default:
                throw new RuntimeException("不支持的导出格式: " + format);
        }
    }
}

