package com.database.model;

import lombok.Data;
import javax.persistence.*;
import java.time.LocalDateTime;

/**
 * 统计查询执行记录实体
 */
@Entity
@Table(name = "statistics_query_record")
@Data
public class StatisticsQueryRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    /**
     * 查询SQL
     */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String sql;
    
    /**
     * 连接ID列表（JSON格式存储）
     */
    @Column(name = "connection_ids", nullable = false, columnDefinition = "TEXT")
    private String connectionIds;
    
    /**
     * 连接名称列表（JSON格式存储）
     */
    @Column(name = "connection_names", columnDefinition = "TEXT")
    private String connectionNames;
    
    /**
     * 执行状态：SUCCESS, FAILED
     */
    @Column(name = "execution_status", length = 20)
    private String executionStatus;
    
    /**
     * 错误信息
     */
    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;
    
    /**
     * 总记录数
     */
    @Column(name = "total_records")
    private Long totalRecords;
    
    /**
     * 执行时间（毫秒）
     */
    @Column(name = "execution_time_ms")
    private Long executionTimeMs;
    
    /**
     * 分页大小
     */
    @Column(name = "page_size")
    private Integer pageSize;
    
    /**
     * 最大返回行数
     */
    @Column(name = "max_rows")
    private Integer maxRows;
    
    /**
     * 查询结果摘要（JSON格式存储，包含各数据源的状态和记录数）
     */
    @Column(name = "result_summary", columnDefinition = "TEXT")
    private String resultSummary;
    
    /**
     * 执行用户名
     */
    @Column(name = "username", length = 50)
    private String username;
    
    /**
     * 创建时间
     */
    @Column(name = "create_time")
    private LocalDateTime createTime;
    
    @PrePersist
    protected void onCreate() {
        createTime = LocalDateTime.now();
    }
}

