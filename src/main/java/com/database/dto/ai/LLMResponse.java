package com.database.dto.ai;

import lombok.Data;

/**
 * LLM响应对象
 */
@Data
public class LLMResponse {
    private String content;
    private Integer promptTokens;
    private Integer completionTokens;
    private Integer totalTokens;
}

