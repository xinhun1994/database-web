package com.database.controller;

import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.model.MaskingRule;
import com.database.service.MaskingRuleService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

// @AI-Begin Mc3Ct 20260625 Claude
/**
 * 脱敏规则管理（仅 ADMIN）。
 */
@RestController
@RequestMapping("/api/masking-rules")
@RequiredArgsConstructor
public class MaskingRuleController {

    private final MaskingRuleService maskingRuleService;

    @GetMapping
    @RequireRole({"ADMIN"})
    public Result<List<MaskingRule>> list() {
        return Result.success(maskingRuleService.findAll());
    }

    @PostMapping
    @RequireRole({"ADMIN"})
    public Result<MaskingRule> create(@RequestBody MaskingRule rule) {
        return Result.success(maskingRuleService.save(rule));
    }

    @PutMapping("/{id}")
    @RequireRole({"ADMIN"})
    public Result<MaskingRule> update(@PathVariable Long id, @RequestBody MaskingRule rule) {
        return Result.success(maskingRuleService.update(id, rule));
    }

    @DeleteMapping("/{id}")
    @RequireRole({"ADMIN"})
    public Result<Void> delete(@PathVariable Long id) {
        maskingRuleService.delete(id);
        return Result.success(null);
    }
}
// @AI-End Mc3Ct 20260625 Claude
