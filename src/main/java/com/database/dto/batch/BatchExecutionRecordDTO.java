package com.database.dto.batch;

import lombok.Data;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 批量执行记录DTO
 */
@Data
public class BatchExecutionRecordDTO {
    private Long id;
    private String taskId;
    private String status;
    private Integer totalScripts;
    private Integer executedScripts;
    private Integer successScripts;
    private Integer failedScripts;
    private Integer progress;
    private String errorMessage;
    private List<BatchExecutionResponse.ScriptExecutionResult> results;
    private LocalDateTime createTime;
    private LocalDateTime completeTime;
    private List<Long> connectionIds;
    // @AI-Begin pQ9rT 20260701 Claude
    private String fileName;
    // @AI-End pQ9rT 20260701 Claude

    // @AI-Begin M3vKp 20260707 Claude
    /** 文件级汇总（按 fileId 分组统计），用于前端层级展示 */
    private List<FileSummary> files;

    @Data
    public static class FileSummary {
        private String fileId;
        private String fileName;
        private Integer totalScripts;
        private Integer successScripts;
        private Integer failedScripts;
    }
    // @AI-End M3vKp 20260707 Claude
}

