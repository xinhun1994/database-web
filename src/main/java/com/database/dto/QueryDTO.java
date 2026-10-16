package com.database.dto;

import lombok.Data;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;

@Data
public class QueryDTO {
    @NotNull(message = "连接ID不能为空")
    private Long connectionId;
    
    @NotBlank(message = "SQL语句不能为空")
    private String sql;
    
    private Integer current = 1;
    private Integer size = 20;
    
    // Redis 数据库索引（0-15）
    private Integer databaseIndex;

    // @AI-Begin Qd9Cf 20260625 Claude
    /** 危险操作二次确认标记：命中危险规则时需前端回带 true 才放行 */
    private Boolean confirmed;
    // @AI-End Qd9Cf 20260625 Claude

    // @AI-Begin G7yQ9 20261016 Claude Code
    /** 查询页签会话 id：携带后执行/事务操作作用于该页签独立的物理连接，页签间互不干扰 */
    private String sessionId;
    // @AI-End G7yQ9 20261016 Claude Code
}

