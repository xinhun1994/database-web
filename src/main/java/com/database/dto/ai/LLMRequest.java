package com.database.dto.ai;

import lombok.Data;
import java.util.List;

/**
 * LLM请求对象
 */
@Data
public class LLMRequest {
    private List<com.database.dto.ai.Message> messages;
    private Double temperature;
    private Integer maxTokens;

    // @AI-Begin Lr4gG 20261015 Claude Code
    /** 可用工具列表（OpenAI tools 协议），为空则普通对话 */
    private List<ToolDefinition> tools;
    /** 工具选择策略：auto / none / 指定 {"type":"function","function":{"name":"..."}} */
    private Object toolChoice;
    // @AI-End Lr4gG 20261015 Claude Code
}
