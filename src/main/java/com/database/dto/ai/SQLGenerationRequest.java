package com.database.dto.ai;

import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import java.util.List;

/**
 * 自然语言生成SQL的请求
 */
@Data
public class SQLGenerationRequest {

    /**
     * 连接ID
     */
    @NotNull(message = "连接ID不能为空")
    private Long connectionId;

    /**
     * 业务需求描述
     */
    @NotBlank(message = "需求描述不能为空")
    private String requirement;

    /**
     * 期望的SQL类型（SELECT/INSERT/UPDATE/DELETE等）
     */
    private String resultType;

    /**
     * 优先使用的表
     */
    private List<String> preferredTables;

    /**
     * 结果限制
     */
    private Integer limit;

    /**
     * 是否需要解释/推理过程
     */
    private Boolean includeExplanation = Boolean.TRUE;

    /**
     * 额外业务上下文
     */
    private String businessContext;

    /**
     * 是否要求格式化SQL
     */
    private Boolean formatSql = Boolean.TRUE;
}

