package com.database.dto;

import lombok.Data;

// @AI-Begin Ep2Dt 20260625 Claude
/**
 * 执行计划：根节点 + 数据库类型 + 总代价 + 原始计划文本。
 */
@Data
public class ExplainTree {
    private String databaseType;
    private Double totalCost;
    private ExplainNode root;
    /** 原始 EXPLAIN 输出（便于排查解析问题） */
    private String raw;
}
// @AI-End Ep2Dt 20260625 Claude
