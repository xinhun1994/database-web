package com.database.model;

import lombok.Data;
import javax.persistence.*;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 批量执行记录实体
 */
@Entity
@Table(name = "batch_execution_record")
@Data
public class BatchExecutionRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    /**
     * 任务ID
     */
    @Column(name = "task_id", nullable = false, unique = true, length = 100)
    private String taskId;
    
    /**
     * 执行状态：RUNNING, COMPLETED, FAILED, CANCELLED
     */
    @Column(name = "status", nullable = false, length = 20)
    private String status;
    
    /**
     * 总脚本数
     */
    @Column(name = "total_scripts")
    private Integer totalScripts;
    
    /**
     * 已执行脚本数
     */
    @Column(name = "executed_scripts")
    private Integer executedScripts;
    
    /**
     * 成功脚本数
     */
    @Column(name = "success_scripts")
    private Integer successScripts;
    
    /**
     * 失败脚本数
     */
    @Column(name = "failed_scripts")
    private Integer failedScripts;
    
    /**
     * 执行进度（0-100）
     */
    @Column(name = "progress")
    private Integer progress;
    
    /**
     * 错误信息
     */
    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;
    
    /**
     * 执行结果详情（JSON格式存储）
     */
    @Column(name = "results", columnDefinition = "TEXT")
    private String results;

    /**
     * 关联的连接ID列表（JSON格式存储）
     */
    @Column(name = "connection_ids", columnDefinition = "TEXT")
    private String connectionIds;
    
    /**
     * 创建时间
     */
    @Column(name = "create_time")
    private LocalDateTime createTime;

    /**
     * 完成时间
     */
    @Column(name = "complete_time")
    private LocalDateTime completeTime;

    // @AI-Begin pQ9rT 20260701 Claude
    /** 文件名 */
    @Column(name = "file_name", length = 500)
    private String fileName;
    // @AI-End pQ9rT 20260701 Claude
    
    @PrePersist
    protected void onCreate() {
        createTime = LocalDateTime.now();
    }
}

