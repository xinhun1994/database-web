package com.database.dto.ai;

// @AI-Begin Dq1uU 20261015 Claude Code

import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;

/**
 * Agent 对话启动请求。
 */
@Data
public class AgentChatRequest {
    @NotNull(message = "连接ID不能为空")
    private Long connectionId;

    @NotBlank(message = "问题不能为空")
    private String question;

    /** 兼容前端轮询协议，M1 不做历史持久化 */
    private String conversationId;
}
// @AI-End Dq1uU 20261015 Claude Code
