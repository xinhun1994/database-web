package com.database.model.ai;

import lombok.Data;

/**
 * Provider 运行时配置（合并 yml 与数据库后的有效值）
 */
@Data
public class AIModelProviderRuntimeConfig {
    private String apiKey;
    private String baseUrl;
    private String model;
    private double temperature = 0.3;
    private int maxTokens = 2000;
    private int connectTimeout = 10000;
    private int readTimeout = 120000;
    private int writeTimeout = 30000;
    private int retryCount = 2;
    private boolean enableThinking = true;
}
