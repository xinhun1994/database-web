package com.database.dto;

import lombok.Data;
import java.io.Serializable;
import java.util.List;
import java.util.Map;

@Data
public class StatisticsQueryResult implements Serializable {
    private static final long serialVersionUID = 1L;
    
    /**
     * 连接ID
     */
    private Long connectionId;
    
    /**
     * 连接名称
     */
    private String connectionName;
    
    /**
     * 查询状态：SUCCESS, FAILED, IN_PROGRESS
     */
    private String status;
    
    /**
     * 错误消息（如果失败）
     */
    private String errorMessage;
    
    /**
     * 当前页数据
     */
    private List<Map<String, Object>> records;
    
    /**
     * 总记录数
     */
    private Long total;
    
    /**
     * 当前页码（从1开始）
     */
    private Integer currentPage;
    
    /**
     * 页大小
     */
    private Integer pageSize;
    
    /**
     * 是否有更多数据
     */
    private Boolean hasMore;
    
    /**
     * 执行时间（毫秒）
     */
    private Long executionTimeMs;
}

