package com.database.dto.batch;

import lombok.Data;
import java.util.List;

/**
 * 批量执行响应
 */
@Data
public class BatchExecutionResponse {
    /**
     * 执行任务ID
     */
    private String taskId;
    
    /**
     * 执行状态：RUNNING, COMPLETED, FAILED, CANCELLED, AWAITING_DECISION（等待用户选择是否继续）
     */
    private String status;
    
    /**
     * 总脚本数
     */
    private Integer totalScripts;
    
    /**
     * 已执行脚本数
     */
    private Integer executedScripts;
    
    /**
     * 成功脚本数
     */
    private Integer successScripts;
    
    /**
     * 失败脚本数
     */
    private Integer failedScripts;
    
    /**
     * 执行进度（0-100）
     */
    private Integer progress;
    
    /**
     * 脚本执行结果列表
     */
    private List<ScriptExecutionResult> results;
    
    /**
     * 错误信息
     */
    private String errorMessage;
    
    /**
     * 等待用户决策时的错误信息（status=AWAITING_DECISION 时有效）
     */
    private PendingErrorDecision pendingErrorDecision;
    
    /**
     * 脚本执行结果
     */
    @Data
    public static class ScriptExecutionResult {
        /**
         * 文件ID
         */
        private String fileId;
        
        /**
         * 文件名
         */
        private String fileName;
        
        /**
         * 脚本在文件中的索引
         */
        private Integer scriptIndex;
        
        /**
         * SQL语句
         */
        private String sql;
        
        /**
         * 执行状态：PENDING, RUNNING, SUCCESS, FAILED
         */
        private String status;
        
        /**
         * 执行时间（毫秒）
         */
        private Long executionTime;
        
        /**
         * 错误信息
         */
        private String errorMessage;
        
        /**
         * 影响行数
         */
        private Integer affectedRows;
        
        /**
         * 数据源连接ID
         */
        private Long connectionId;
        
        /**
         * 数据源名称
         */
        private String connectionName;
    }
    
    /** 等待用户决策时的错误详情 */
    @Data
    public static class PendingErrorDecision {
        private String fileName;
        private Integer scriptIndex;
        private String sql;
        private String errorMessage;
    }
}

