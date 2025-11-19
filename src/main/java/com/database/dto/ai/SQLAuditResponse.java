package com.database.dto.ai;

import lombok.Data;

import java.util.List;

/**
 * SQL安全审计响应
 */
@Data
public class SQLAuditResponse {
    /**
     * 综合风险等级：HIGH、MEDIUM、LOW
     */
    private String riskLevel;
    
    /**
     * 是否允许执行
     */
    private Boolean allowed;
    
    /**
     * 拒绝或警告原因
     */
    private String reason;
    
    /**
     * 审计发现的问题
     */
    private List<SQLAuditIssue> issues;
    
    /**
     * 推荐的整改措施
     */
    private List<String> recommendations;
    
    /**
     * 审计总结
     */
    private String summary;
}


