package com.database.dto.ai;

import lombok.Data;

/**
 * SQL安全审计问题
 */
@Data
public class SQLAuditIssue {
    /**
     * 问题类型：SQL_INJECTION、PRIVILEGE、DANGEROUS_OPERATION等
     */
    private String type;
    
    /**
     * 严重程度：HIGH、MEDIUM、LOW
     */
    private String severity;
    
    /**
     * 问题标题
     */
    private String title;
    
    /**
     * 问题描述
     */
    private String description;
    
    /**
     * 问题所在SQL位置（如WHERE子句、FROM子句等）
     */
    private String location;
    
    /**
     * 修复建议
     */
    private String suggestion;
    
    /**
     * 参考信息或最佳实践链接
     */
    private String reference;
}


