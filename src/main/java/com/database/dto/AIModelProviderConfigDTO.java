package com.database.dto;

import lombok.Data;

import javax.validation.constraints.DecimalMax;
import javax.validation.constraints.DecimalMin;
import javax.validation.constraints.Min;

/**
 * 单个大模型 Provider 配置（页面可编辑）
 */
@Data
public class AIModelProviderConfigDTO {

    /** 写入时填写；读取时已配置则不回显明文 */
    private String apiKey;

    /** 是否已配置 API Key（只读） */
    private Boolean apiKeyConfigured;

    private String baseUrl;
    private String model;

    @DecimalMin("0.0")
    @DecimalMax("2.0")
    private Double temperature;

    @Min(1)
    private Integer maxTokens;

    @Min(1000)
    private Integer connectTimeout;

    @Min(1000)
    private Integer readTimeout;

    @Min(1000)
    private Integer writeTimeout;

    @Min(0)
    private Integer retryCount;

    /** 豆包专用：思考模式 */
    private Boolean enableThinking;
}
