package com.database.controller;

import com.database.annotation.Audited;
import com.database.annotation.RequireResourceAccess;
import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.dto.ExportDTO;
import com.database.model.ExportTask;
import com.database.service.ExportTaskService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.io.File;
import java.util.List;

// @AI-Begin Et7Ct 20260625 Claude
/**
 * 异步导出任务：提交返回 taskId，前端轮询状态后下载；超限走审批。
 */
@RestController
@RequestMapping("/api/export-tasks")
@RequiredArgsConstructor
@Slf4j
public class ExportTaskController {

    private final ExportTaskService exportTaskService;

    @PostMapping
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    @Audited(action = "EXPORT")
    // @AI-Begin Ba6Ct 20260625 Claude
    @RequireResourceAccess(permission = "READ")
    // @AI-End Ba6Ct 20260625 Claude
    public Result<ExportTask> submit(@Valid @RequestBody ExportDTO dto) {
        return Result.accepted(exportTaskService.submit(dto));
    }

    @GetMapping("/{id}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<ExportTask> getTask(@PathVariable Long id) {
        return Result.success(exportTaskService.getTask(id));
    }

    @GetMapping
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<ExportTask>> listMine() {
        return Result.success(exportTaskService.listMine());
    }

    @PostMapping("/{id}/approve")
    @RequireRole({"ADMIN"})
    public Result<ExportTask> approve(@PathVariable Long id) {
        return Result.success(exportTaskService.approve(id));
    }

    @GetMapping("/{id}/download")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public ResponseEntity<FileSystemResource> download(@PathVariable Long id) {
        ExportTask task = exportTaskService.getTask(id);
        if (!"SUCCESS".equals(task.getStatus()) || task.getFilePath() == null) {
            return ResponseEntity.badRequest().build();
        }
        File file = new File(task.getFilePath());
        if (!file.exists()) {
            return ResponseEntity.notFound().build();
        }
        // @AI-Begin ET013 20260626 Claude
        MediaType contentType;
        String name = file.getName();
        if (name.endsWith(".xlsx")) {
            contentType = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        } else if (name.endsWith(".sql")) {
            contentType = MediaType.parseMediaType("text/plain;charset=UTF-8");
        } else {
            contentType = MediaType.APPLICATION_JSON;
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + file.getName())
                .contentType(contentType)
                .body(new FileSystemResource(file));
        // @AI-End ET013 20260626 Claude
    }
}
// @AI-End Et7Ct 20260625 Claude
