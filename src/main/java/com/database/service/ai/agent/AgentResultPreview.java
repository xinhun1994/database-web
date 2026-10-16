package com.database.service.ai.agent;

// @AI-Begin Ag1cC 20261015 Claude Code

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 只读查询结果预览（回传模型与前端共用的精简结构）。
 */
@Data
public class AgentResultPreview {
    /** 列名（取首行 key，保持 JDBC 列顺序） */
    private List<String> columns;
    /** 行数据（已截断到预览上限） */
    private List<Map<String, Object>> rows;
    /** 总行数（分页统计，可能为 null） */
    private Long total;
    /** 是否因行数上限被截断 */
    private boolean truncated;
}
// @AI-End Ag1cC 20261015 Claude Code
