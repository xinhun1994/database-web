package com.database.dto.ai;

import lombok.Data;
import java.util.List;

/**
 * 轮询响应对象
 */
@Data
public class ChatPollResponse {
    /**
     * 任务ID
     */
    private String taskId;
    
    /**
     * 状态：thinking, streaming, complete, error
     */
    private String status;
    
    /**
     * 当前已接收的内容
     */
    private String currentContent;
    
    /**
     * 是否完成
     */
    private Boolean completed;
    
    /**
     * 完整响应（仅在完成时返回）
     */
    private ChatResponse response;
    
    /**
     * 错误信息（仅在错误时返回）
     */
    private String errorMessage;
    
    /**
     * 增量内容（本次轮询新增的内容）
     */
    private String incrementalContent;
}

