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
}

