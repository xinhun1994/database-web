package com.database.service.ai.agent;

// @AI-Begin Ag9kK 20261015 Claude Code

import lombok.Data;

/**
 * 工具执行结果：{@code modelText} 以 role=tool 消息回灌模型；
 * {@code stepId} 关联开始事件，预览/影响行数/错误写入结果事件。
 */
@Data
public class AgentToolResult {
    private boolean success;
    /** 回灌给模型的文本（JSON 或说明） */
    private String modelText;
    /** 关联的开始事件 stepId（由执行器补） */
    private String stepId;
    private AgentResultPreview preview;
    private Integer affectedRows;
    private String errorMessage;
    /** 非结构化文本输出（如表清单） */
    private String text;

    public static AgentToolResult ok(String modelText) {
        AgentToolResult r = new AgentToolResult();
        r.success = true;
        r.modelText = modelText;
        return r;
    }

    public static AgentToolResult fail(String message) {
        AgentToolResult r = new AgentToolResult();
        r.success = false;
        r.modelText = "{\"error\":\"" + message.replace("\"", "'") + "\"}";
        r.errorMessage = message;
        return r;
    }
}
// @AI-End Ag9kK 20261015 Claude Code
