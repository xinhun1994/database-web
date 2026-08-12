package com.database.dto.ai;

import lombok.Data;
import java.util.List;

/**
 * SQL错误分析与修复响应
 */
@Data
public class SQLErrorFixResponse {
    /**
     * 错误原因分析
     */
    private String errorAnalysis;

    /**
     * 修复建议
     */
    private String fixSuggestion;

    /**
     * 修复后的SQL
     */
    private String fixedSql;

    /**
     * 详细修复步骤
     */
    private List<String> fixSteps;

    /**
     * 相关数据库对象（表、列等）
     */
    private List<String> relatedObjects;

    /**
     * 预防建议
     */
    private String preventionAdvice;

    // @AI-Begin Ef3Qw 20260721 Claude
    /**
     * 多轮自动对话实际轮数
     */
    private Integer analysisRounds;

    /**
     * 每轮思考摘要（大模型连续对话直至最终结论的思考链路）
     */
    private List<RoundThought> thoughtProcess;
    // @AI-End Ef3Qw 20260721 Claude
}
