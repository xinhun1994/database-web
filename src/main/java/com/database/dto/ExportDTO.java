package com.database.dto;

import lombok.Data;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import java.util.List;

@Data
public class ExportDTO {
    @NotNull(message = "连接ID不能为空")
    private Long connectionId;
    
    @NotBlank(message = "SQL语句不能为空")
    private String sql;
    
    @NotBlank(message = "导出格式不能为空")
    private String format; // INSERT, UPDATE, EXCEL, JSON
    
    // 表名（用于SQL导出）
    private String tableName;
    
    // 主键列表（用于UPDATE导出）
    private List<String> primaryKeys;
    
    // 导出范围：CURRENT_PAGE（当前页）或 ALL（所有数据）
    private String exportScope = "ALL";
    
    // 当前页（用于导出当前页）
    private Integer current;
    
    // 每页大小（用于导出当前页）
    private Integer size;
    
    // 分片大小（用于导出所有数据时的分批处理，默认10000）
    private Integer batchSize = 10000;

    // @AI-Begin I9aS2 20261016 Claude Code
    /** 查询页签会话 id：携带后导出与该页签的查询/未提交更改处于同一事务上下文 */
    private String sessionId;
    // @AI-End I9aS2 20261016 Claude Code
}


