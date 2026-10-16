package com.database.dto.ai;

// @AI-Begin Dq4xX 20261015 Claude Code

import lombok.Data;

import java.time.LocalDateTime;

/**
 * Agent 会话列表项。
 */
@Data
public class AgentConversationDTO {
    private String conversationId;
    private Long connectionId;
    private String title;
    private String lastTaskId;
    private String lastTaskStatus;
    private LocalDateTime updateTime;
}
// @AI-End Dq4xX 20261015 Claude Code
