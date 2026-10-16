package com.database.service.ai;

// @AI-Begin Ac7sS 20261015 Claude Code

import com.database.dto.ai.AgentConversationDTO;
import com.database.dto.ai.AgentConversationHistoryDTO;
import com.database.service.ai.agent.AgentIdentity;

import java.util.List;

/**
 * Agent 对话编排服务：启动工具调用循环任务、处理写操作审批与取消。
 */
public interface AgentChatService {

    /**
     * 启动一次 agent 任务，返回 taskId 供轮询。
     */
    String startTask(Long connectionId, String question, String conversationId, AgentIdentity identity);

    /**
     * 提交写操作审批决定（仅任务属主、且具备写角色可批准）。
     */
    boolean submitDecision(String taskId, String username, String stepId,
                          boolean approved, String editedSql);

    /**
     * 取消任务，待审批动作按拒绝处理。
     */
    boolean cancel(String taskId, String username);

    // @AI-Begin As9uU 20261015 Claude Code
    /** 最近会话列表（connectionId 为空则全部） */
    List<AgentConversationDTO> listConversations(String username, Long connectionId);

    /** 读取会话历史（仅属主） */
    AgentConversationHistoryDTO getHistory(String username, String conversationId);
    // @AI-End As9uU 20261015 Claude Code
}
// @AI-End Ac7sS 20261015 Claude Code
