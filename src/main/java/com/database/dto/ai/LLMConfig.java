package com.database.dto.ai;

import lombok.Data;

/**
 * LLM配置对象
 */
@Data
public class LLMConfig {
    private String name;
    private String baseUrl;
    private String model;
    private Double temperature;
    private Integer maxTokens;
}

