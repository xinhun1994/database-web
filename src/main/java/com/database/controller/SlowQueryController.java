package com.database.controller;

import com.database.annotation.RequireRole;
import com.database.common.PageResult;
import com.database.common.Result;
import com.database.model.SlowQueryLog;
import com.database.repository.SlowQueryLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.*;

// @AI-Begin Sq5Ct 20260625 Claude
/**
 * 慢查询入口：按时间倒序分页查看（ADMIN/EXECUTE）。
 */
@RestController
@RequestMapping("/api/slow-queries")
@RequiredArgsConstructor
public class SlowQueryController {

    private final SlowQueryLogRepository slowQueryLogRepository;

    @GetMapping
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<PageResult<SlowQueryLog>> list(
            @RequestParam(defaultValue = "1") int current,
            @RequestParam(defaultValue = "20") int size) {
        Page<SlowQueryLog> page = slowQueryLogRepository.findAllByOrderByCreateTimeDesc(
                PageRequest.of(Math.max(current - 1, 0), size));
        return Result.success(new PageResult<>(page.getContent(), page.getTotalElements(), current, size));
    }
}
// @AI-End Sq5Ct 20260625 Claude
