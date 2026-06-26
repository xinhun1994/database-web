package com.database.controller;

import com.database.annotation.AIEndpoint;
import com.database.annotation.RequireResourceAccess;
import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.dto.ExplainTree;
import com.database.dto.QueryDTO;
import com.database.service.ExplainService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;

// @AI-Begin Ep5Ct 20260625 Claude
/**
 * 原生执行计划：按库方言 EXPLAIN，返回执行计划树。
 */
@RestController
@RequestMapping("/api/explain")
@RequiredArgsConstructor
public class ExplainController {

    private final ExplainService explainService;

    @PostMapping
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    @RequireResourceAccess(permission = "READ")
    public Result<ExplainTree> explain(@Valid @RequestBody QueryDTO dto) {
        return Result.success(explainService.explain(dto.getConnectionId(), dto.getSql()));
    }

    // @AI-Begin Ea5Ct 20260626 Claude
    // 执行计划 AI 解读（叠加辅助）
    @PostMapping("/analyze")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    @RequireResourceAccess(permission = "READ")
    @AIEndpoint("EXPLAIN_ANALYSIS")
    public Result<String> analyze(@Valid @RequestBody QueryDTO dto) {
        return Result.success(explainService.analyze(dto.getConnectionId(), dto.getSql()));
    }
    // @AI-End Ea5Ct 20260626 Claude
}
// @AI-End Ep5Ct 20260625 Claude
