package com.database.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

// @AI-Begin Gr1Es 20260625 Claude
/**
 * 危险 SQL 静态预检结果。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class GuardResult {
    /** READ_ONLY 命中 → 直接拦截 */
    private boolean blocked;
    /** 命中危险规则或 CONFIRM 模式 → 需二次确认 */
    private boolean needConfirm;
    /** 命中的规则：NO_WHERE / FULL_UPDATE / DROP / TRUNCATE / OVER_THRESHOLD / READ_ONLY */
    private List<String> hitRules;
    /** 预估影响行数（不可估算时为 null） */
    private Long estimatedRows;
}
// @AI-End Gr1Es 20260625 Claude
