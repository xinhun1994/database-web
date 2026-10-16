package com.database.dto.ai;

import lombok.Data;
import lombok.NoArgsConstructor;

// @AI-Begin Tc1aB 20261015 Claude Code
/**
 * 模型返回的工具调用（OpenAI tools 协议）。
 */
@Data
@NoArgsConstructor
public class ToolCall {
    /** 工具调用 ID，回填 tool 角色消息时原样带回 */
    private String id;
    /** 协议类型，固定 function */
    private String type = "function";
    private Function function = new Function();

    public ToolCall(String id, String name, String arguments) {
        this.id = id;
        this.function = new Function();
        this.function.setName(name);
        this.function.setArguments(arguments);
    }

    @Data
    @NoArgsConstructor
    public static class Function {
        /** 工具名 */
        private String name;
        /** 入参原始 JSON 字符串 */
        private String arguments;
    }
}
// @AI-End Tc1aB 20261015 Claude Code
