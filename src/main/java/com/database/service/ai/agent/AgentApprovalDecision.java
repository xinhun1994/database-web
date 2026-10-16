package com.database.service.ai.agent;

// @AI-Begin Ag3eE 20261015 Claude Code

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 写操作人工审批决定。
 */
@Data
@AllArgsConstructor
public class AgentApprovalDecision {
    /** 是否批准执行 */
    private boolean approved;
    /** 用户在确认卡上编辑后的 SQL（为空表示按原文执行） */
    private String editedSql;

    public static AgentApprovalDecision reject() {
        return new AgentApprovalDecision(false, null);
    }
}
// @AI-End Ag3eE 20261015 Claude Code
