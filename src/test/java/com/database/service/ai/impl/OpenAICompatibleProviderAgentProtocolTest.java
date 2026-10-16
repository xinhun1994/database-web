package com.database.service.ai.impl;

// @AI-Begin Tp6tT 20261015 Claude Code

import com.database.dto.ai.LLMRequest;
import com.database.dto.ai.LLMResponse;
import com.database.dto.ai.Message;
import com.database.dto.ai.ToolCall;
import com.database.dto.ai.ToolDefinition;
import com.database.enums.AIModelProviderType;
import com.database.model.ai.AIModelProviderRuntimeConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Agent 工具调用协议：Provider 请求体需携带 tools/tool_choice，响应需解析 tool_calls。
 */
class OpenAICompatibleProviderAgentProtocolTest {

    private OpenAICompatibleProvider provider;
    private AIModelProviderRuntimeConfig config;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        config = new AIModelProviderRuntimeConfig();
        config.setBaseUrl("https://api.example.com/v1");
        config.setApiKey("test-key");
        config.setModel("test-model");
        config.setTemperature(0.3);
        config.setMaxTokens(2000);
        provider = new OpenAICompatibleProvider(
                "p1", "测试", AIModelProviderType.GENERIC, config, objectMapper);
    }

    @Test
    @DisplayName("请求体包含 tools 定义与 tool_choice")
    void requestBodyContainsTools() throws Exception {
        Map<String, Object> schema = new HashMap<>();
        schema.put("type", "object");
        schema.put("properties", Collections.singletonMap("sql",
                Collections.singletonMap("type", "string")));
        schema.put("required", Collections.singletonList("sql"));

        LLMRequest request = new LLMRequest();
        request.setMessages(Collections.singletonList(new Message("user", "你好")));
        request.setTools(Collections.singletonList(
                new ToolDefinition("run_select_sql", "执行查询", schema)));
        request.setToolChoice("auto");

        Map<String, Object> body = provider.buildRequestBody(request, config, false);
        JsonNode toolsNode = objectMapper.valueToTree(body.get("tools"));
        assertEquals(1, toolsNode.size());
        assertEquals("function", toolsNode.get(0).get("type").asText());
        assertEquals("run_select_sql", toolsNode.get(0).get("function").get("name").asText());
        assertTrue(toolsNode.get(0).get("function").get("parameters").has("properties"));
        assertEquals("auto", body.get("tool_choice"));
    }

    @Test
    @DisplayName("assistant/tool 消息序列化为工具协议字段")
    void messagesContainToolRoles() throws Exception {
        ToolCall toolCall = new ToolCall("call_1", "run_select_sql", "{\"sql\":\"select 1\"}");
        LLMRequest request = new LLMRequest();
        request.setMessages(Arrays.asList(
                Message.assistantWithToolCalls(null, Collections.singletonList(toolCall)),
                Message.tool("call_1", "run_select_sql", "{\"rows\":[]}")));
        request.setTools(Collections.singletonList(
                new ToolDefinition("run_select_sql", "执行查询", null)));

        Map<String, Object> body = provider.buildRequestBody(request, config, false);
        JsonNode messages = objectMapper.valueToTree(body.get("messages"));
        assertEquals("assistant", messages.get(0).get("role").asText());
        assertEquals("call_1",
                messages.get(0).get("tool_calls").get(0).get("id").asText());
        assertEquals("run_select_sql",
                messages.get(0).get("tool_calls").get(0).get("function").get("name").asText());
        assertEquals("{\"sql\":\"select 1\"}",
                messages.get(0).get("tool_calls").get(0).get("function").get("arguments").asText());
        assertEquals("tool", messages.get(1).get("role").asText());
        assertEquals("call_1", messages.get(1).get("tool_call_id").asText());
        // 普通对话不带 tools 时请求体不应出现 tools 字段
        LLMRequest plain = new LLMRequest();
        plain.setMessages(Collections.singletonList(new Message("user", "hi")));
        Map<String, Object> plainBody = provider.buildRequestBody(plain, config, false);
        assertNull(plainBody.get("tools"));
    }

    @Test
    @DisplayName("解析带 tool_calls 的同步响应")
    void parseToolCallsResponse() throws Exception {
        String json = "{"
                + "\"choices\":[{\"finish_reason\":\"tool_calls\",\"message\":{"
                + "\"role\":\"assistant\",\"content\":null,"
                + "\"tool_calls\":[{\"id\":\"call_9\",\"type\":\"function\","
                + "\"function\":{\"name\":\"list_tables\",\"arguments\":\"{}\"}}]"
                + "}}],"
                + "\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5,\"total_tokens\":15}}";

        LLMResponse response = provider.parseResponse(json);
        assertEquals("tool_calls", response.getFinishReason());
        List<ToolCall> calls = response.getToolCalls();
        assertNotNull(calls);
        assertEquals(1, calls.size());
        assertEquals("call_9", calls.get(0).getId());
        assertEquals("list_tables", calls.get(0).getFunction().getName());
        assertEquals("{}", calls.get(0).getFunction().getArguments());
        assertEquals(15, response.getTotalTokens());
    }
}
// @AI-End Tp6tT 20261015 Claude Code
