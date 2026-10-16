package com.database.dto.ai;

import lombok.Data;

import java.util.List;

/**
 * LLM响应对象
 */
@Data
public class LLMResponse {
    private String content;
    private Integer promptTokens;
    private Integer completionTokens;
    private Integer totalTokens;

    // @AI-Begin Ls5hH 20261015 Claude Code
    /** stop / length / tool_calls 等结束原因 */
    private String finishReason;
    /** 模型请求的工具调用 */
    private List<ToolCall> toolCalls;
    // @AI-End Ls5hH 20261015 Claude Code
}
