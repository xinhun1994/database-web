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
}

