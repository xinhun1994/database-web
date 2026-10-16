package com.database.dto.ai;

// @AI-Begin Dq5yY 20261015 Claude Code

import lombok.Data;

import java.util.List;

/**
 * Agent 会话历史（消息 + 可接续的最近任务）。
 */
@Data
public class AgentConversationHistoryDTO {
    private AgentConversationDTO conversation;
    private List<AgentHistoryMessageDTO> messages;
}
// @AI-End Dq5yY 20261015 Claude Code
