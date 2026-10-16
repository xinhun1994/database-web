package com.database.dto;

import lombok.Data;

import javax.validation.constraints.NotNull;

/**
 * AI 子功能开关（页面可配置）
 */
@Data
public class AIFeatureFlagsDTO {

    @NotNull
    private Boolean sqlGeneration;

    @NotNull
    private Boolean sqlOptimization;

    @NotNull
    private Boolean queryAnalysis;

    @NotNull
    private Boolean chat;

    // @AI-Begin Af1aG 20261015 Claude Code
    /** Agent 对话（可操作数据库）开关，空值按 yml 默认处理 */
    private Boolean agent;
    // @AI-End Af1aG 20261015 Claude Code

    @NotNull
    private Boolean sqlAudit;

    @NotNull
    private Boolean errorFix;

    @NotNull
    private Boolean autocomplete;

    @NotNull
    private Boolean insights;

    /** 执行 SQL 前强制安全审计，HIGH 风险阻断 */
    @NotNull
    private Boolean auditEnforceOnExecute;
}
