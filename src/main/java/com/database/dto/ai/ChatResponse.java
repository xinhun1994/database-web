package com.database.dto.ai;

import lombok.Data;
import java.util.List;

/**
 * 智能问答响应对象
 */
@Data
public class ChatResponse {
    private String answer;
    private String conversationId;
    private List<String> suggestedQuestions;
    private List<String> relatedTables;
    private Boolean isSpecialResponse; // 标识是否为特殊回复
}

