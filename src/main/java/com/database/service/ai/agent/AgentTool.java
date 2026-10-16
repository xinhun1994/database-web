package com.database.service.ai.agent;

// @AI-Begin Ag8jJ 20261015 Claude Code

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Map;

/**
 * Agent 可调用工具：向模型暴露定义，在编排循环内执行。
 */
public interface AgentTool {

    /** 工具名（模型据此调用） */
    String name();

    /** 给模型看的中文说明 */
    String description();

    /** 入参 JSON Schema */
    Map<String, Object> parametersSchema();

    /**
     * 执行工具。
     *
     * @param args 模型给出的入参（原始 JSON 树）
     * @param ctx  执行上下文（身份/事件/审批）
     * @return 工具结果（成功与否 + 回灌模型的文本 + 前端步骤）
     */
    AgentToolResult execute(JsonNode args, AgentExecutionContext ctx);
}
// @AI-End Ag8jJ 20261015 Claude Code
