package com.database.dto.ai;

import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;

/**
 * SQL智能补全请求
 */
@Data
public class SQLAutocompleteRequest {
    @NotNull(message = "连接ID不能为空")
    private Long connectionId;
    
    /**
     * 光标之前的上下文（可部分SQL）
     */
    @NotBlank(message = "上下文不能为空")
    private String context;
    
    /**
     * 光标位置信息
     */
    @NotNull(message = "光标位置不能为空")
    private CursorPosition position;
    
    /**
     * 是否包含整段SQL
     */
    private String fullSql;
    
    @Data
    public static class CursorPosition {
        private int line;
        private int column;
    }
}


