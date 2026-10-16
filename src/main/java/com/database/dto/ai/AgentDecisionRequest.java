package com.database.dto.ai;

// @AI-Begin Dq2vV 20261015 Claude Code

import lombok.Data;

import javax.validation.constraints.NotBlank;

/**
 * 写操作审批决定请求。
 */
@Data
public class AgentDecisionRequest {
    @NotBlank(message = "步骤ID不能为空")
    private String stepId;

    /** 是否批准执行 */
    private boolean approved;

    /** 用户在确认卡上编辑后的 SQL（可空） */
    private String editedSql;
}
// @AI-End Dq2vV 20261015 Claude Code
