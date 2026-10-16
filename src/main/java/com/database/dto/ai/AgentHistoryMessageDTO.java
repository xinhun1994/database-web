package com.database.dto.ai;

// @AI-Begin Dq6zZ 20261015 Claude Code

import lombok.Data;

import java.time.LocalDateTime;

/**
 * Agent 历史消息。stepsJson 为该轮工具步骤事件数组 JSON，前端回放用。
 */
@Data
public class AgentHistoryMessageDTO {
    private String role;
    private String content;
    private String stepsJson;
    private boolean errorFlag;
    private LocalDateTime createTime;
}
// @AI-End Dq6zZ 20261015 Claude Code
