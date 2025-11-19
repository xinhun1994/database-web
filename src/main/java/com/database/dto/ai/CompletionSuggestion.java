package com.database.dto.ai;

import lombok.Data;

/**
 * AI补全建议
 */
@Data
public class CompletionSuggestion {
    /**
     * 建议展示的标签
     */
    private String label;
    
    /**
     * 插入到编辑器中的文本
     */
    private String insertText;
    
    /**
     * 建议类型或图标（如KEYWORD、SNIPPET、TABLE等）
     */
    private String kind;
    
    /**
     * 详细描述
     */
    private String detail;
    
    /**
     * 额外说明或文档
     */
    private String documentation;
}


