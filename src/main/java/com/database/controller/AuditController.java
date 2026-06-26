package com.database.controller;

import com.database.annotation.RequireRole;
import com.database.common.PageResult;
import com.database.common.Result;
import com.database.model.AuditLog;
import com.database.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;

// @AI-Begin Au7Ct 20260625 Claude
/**
 * 审计中心：按用户/连接/时间/操作类型分页检索（仅 ADMIN）。
 */
@RestController
@RequestMapping("/api/audit")
@RequiredArgsConstructor
public class AuditController {

    private final AuditService auditService;

    @GetMapping
    @RequireRole({"ADMIN"})
    public Result<PageResult<AuditLog>> search(
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) Long connectionId,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime start,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime end,
            @RequestParam(defaultValue = "1") int current,
            @RequestParam(defaultValue = "20") int size) {
        return Result.success(
                auditService.search(username, action, connectionId, start, end, current, size));
    }
}
// @AI-End Au7Ct 20260625 Claude
