package com.database.dto.ai;

import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;

/**
 * SQL安全审计请求
 */
@Data
public class SQLAuditRequest {
    /**
     * 数据库连接ID
     */
    @NotNull(message = "连接ID不能为空")
    private Long connectionId;
    
    /**
     * 待审计的SQL语句
     */
    @NotBlank(message = "SQL语句不能为空")
    private String sql;
    
    /**
     * 发起审计的用户ID
     */
    private Long userId;
    
    /**
     * 用户角色（ADMIN/EXECUTE/QUERY等）
     */
    private String userRole;
    
    /**
     * 业务上下文或标签（可选）
     */
    private String context;
}


