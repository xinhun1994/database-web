package com.database.dto.ai;

import lombok.Data;
import java.util.Map;

/**
 * 智能问答请求对象
 */
@Data
public class ChatRequest {
    private Long connectionId;
    private String question;
    private String conversationId;
    private Map<String, Object> context;
}

