package com.database.dto.ai;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 消息对象
 */
@Data
@NoArgsConstructor
// @AI-Begin Me3fF 20261015 Claude Code
// 支持 agent 工具调用：assistant 可携带 toolCalls，role=tool 时以 toolCallId 关联结果
public class Message {
    private String role; // system, user, assistant, tool
    private String content;
    /** role=tool 时对应的工具调用 ID */
    private String toolCallId;
    /** 工具名（role=tool 时回传，便于排查） */
    private String name;
    /** assistant 请求的工具调用 */
    private List<ToolCall> toolCalls;

    /** 兼容旧调用：两参构造 */
    public Message(String role, String content) {
        this.role = role;
        this.content = content;
    }

    public static Message tool(String toolCallId, String name, String content) {
        Message message = new Message();
        message.setRole("tool");
        message.setToolCallId(toolCallId);
        message.setName(name);
        message.setContent(content);
        return message;
    }

    public static Message assistantWithToolCalls(String content, List<ToolCall> toolCalls) {
        Message message = new Message();
        message.setRole("assistant");
        message.setContent(content);
        message.setToolCalls(toolCalls);
        return message;
    }
}
// @AI-End Me3fF 20261015 Claude Code
