package com.database.dto;

import lombok.Data;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotEmpty;
import java.util.List;

@Data
public class StatisticsQueryRequest {
    /**
     * 连接ID列表（多数据源）
     */
    @NotEmpty(message = "至少选择一个数据源")
    private List<Long> connectionIds;
    
    /**
     * SQL查询语句（支持动态参数 ${paramName}）
     */
    @NotBlank(message = "SQL语句不能为空")
    private String sql;
    
    /**
     * 分页大小（默认1000，用于大数据量查询）
     */
    private Integer pageSize = 1000;
    
    /**
     * 最大返回行数（可选，用于限制总返回数量，防止内存溢出）
     */
    private Integer maxRows;
}

