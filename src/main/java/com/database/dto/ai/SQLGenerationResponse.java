package com.database.dto.ai;

import lombok.Data;

import java.util.List;

/**
 * SQL生成功能返回
 */
@Data
public class SQLGenerationResponse {

    /**
     * AI生成的SQL
     */
    private String generatedSql;

    /**
     * 概要解释
     */
    private String explanation;

    /**
     * 推理步骤
     */
    private List<String> reasoningSteps;

    /**
     * 涉及的表
     */
    private List<String> tables;

    /**
     * 需要绑定的参数
     */
    private List<String> parameters;

    /**
     * 校验/执行建议
     */
    private List<String> validationTips;

    /**
     * 可信度评分
     */
    private Double confidence;
}

