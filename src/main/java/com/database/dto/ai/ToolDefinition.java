package com.database.dto.ai;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

// @AI-Begin Td2cD 20261015 Claude Code
/**
 * 提供给模型的工具定义（OpenAI tools 协议）。
 */
@Data
@NoArgsConstructor
public class ToolDefinition {
    /** 协议类型，固定 function */
    private String type = "function";
    private Function function = new Function();

    public ToolDefinition(String name, String description, Map<String, Object> parameters) {
        this.function = new Function();
        this.function.setName(name);
        this.function.setDescription(description);
        this.function.setParameters(parameters);
    }

    @Data
    @NoArgsConstructor
    public static class Function {
        /** 工具名 */
        private String name;
        /** 给模型看的工具说明 */
        private String description;
        /** JSON Schema 入参描述 */
        private Map<String, Object> parameters;
    }
}
// @AI-End Td2cD 20261015 Claude Code
