package com.database.service.ai.impl;

import com.database.dto.ai.LLMRequest;
import com.database.dto.ai.LLMResponse;
import com.database.dto.ai.Message;
import com.database.enums.AIModelProviderType;
import com.database.model.ai.AIModelProviderRuntimeConfig;
import com.fasterxml.jackson.databind.ObjectMapper;
import okio.Buffer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// @AI-Begin y7Gs2 20260929 Claude Code
/**
 * 通用 OpenAI 协议 Provider 的方言规则与响应解析测试。
 *
 * <p>最重要的规则：{@code enable_thinking} 是豆包扩展字段，只能发给豆包方言 ——
 * 严格的 OpenAI 兼容服务会因未知字段拒绝请求。网络路径通过包级可见方法绕过。
 */
class OpenAICompatibleProviderTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    /** Provider 实例与其运行期配置快照，便于测试直接复用同一份配置 */
    private static final class Fixture {
        private final OpenAICompatibleProvider provider;
        private final AIModelProviderRuntimeConfig config;

        private Fixture(OpenAICompatibleProvider provider, AIModelProviderRuntimeConfig config) {
            this.provider = provider;
            this.config = config;
        }
    }

    private Fixture newProvider(AIModelProviderType type, boolean enableThinking) {
        AIModelProviderRuntimeConfig config = new AIModelProviderRuntimeConfig();
        config.setApiKey("sk-test");
        config.setBaseUrl("https://endpoint.example.com/v1");
        config.setModel("test-model");
        config.setEnableThinking(enableThinking);
        return new Fixture(new OpenAICompatibleProvider(
                "entry-1", "测试端点", type, config, objectMapper), config);
    }

    private LLMRequest newRequest() {
        LLMRequest request = new LLMRequest();
        request.setMessages(Collections.singletonList(new Message("user", "你好")));
        return request;
    }

    @Test
    @DisplayName("通用与 DeepSeek 方言不发送 enable_thinking")
    void genericAndDeepseekDialectsOmitEnableThinking() {
        for (AIModelProviderType type : new AIModelProviderType[]{
                AIModelProviderType.GENERIC, AIModelProviderType.DEEPSEEK}) {
            Fixture fixture = newProvider(type, true);
            Map<String, Object> body = fixture.provider.buildRequestBody(
                    newRequest(), fixture.config, false);

            assertFalse(body.containsKey("enable_thinking"), type + " 不应发送 enable_thinking");
        }
    }

    @Test
    @DisplayName("豆包方言开启思考模式时发送 enable_thinking，关闭时不发送")
    void doubaoDialectSendsEnableThinkingOnlyWhenEnabled() {
        Fixture thinking = newProvider(AIModelProviderType.DOUBAO, true);
        Map<String, Object> body = thinking.provider.buildRequestBody(
                newRequest(), thinking.config, false);
        assertEquals(Boolean.TRUE, body.get("enable_thinking"));

        Fixture quiet = newProvider(AIModelProviderType.DOUBAO, false);
        Map<String, Object> quietBody = quiet.provider.buildRequestBody(
                newRequest(), quiet.config, true);
        assertFalse(quietBody.containsKey("enable_thinking"));
        assertEquals(Boolean.TRUE, quietBody.get("stream"));
    }

    @Test
    @DisplayName("Base URL 末尾斜杠被规范化")
    void normalizeBaseUrlTrimsTrailingSlash() {
        Fixture fixture = newProvider(AIModelProviderType.GENERIC, false);

        assertEquals("https://x/v1", fixture.provider.normalizeBaseUrl("https://x/v1/"));
        assertEquals("https://x/v1", fixture.provider.normalizeBaseUrl("https://x/v1"));
        assertEquals("", fixture.provider.normalizeBaseUrl(null));
    }

    @Test
    @DisplayName("非流式响应读取 content 与 usage")
    void parseResponseReadsContentAndUsage() throws Exception {
        Fixture fixture = newProvider(AIModelProviderType.GENERIC, false);
        String body = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"OK\"}}],"
                + "\"usage\":{\"prompt_tokens\":3,\"completion_tokens\":1,\"total_tokens\":4}}";

        LLMResponse response = fixture.provider.parseResponse(body);

        assertEquals("OK", response.getContent());
        assertEquals(3, response.getPromptTokens());
        assertEquals(4, response.getTotalTokens());
    }

    @Test
    @DisplayName("content 为空时回落到 reasoning_content（推理模型通用行为）")
    void parseResponseFallsBackToReasoningContent() throws Exception {
        Fixture fixture = newProvider(AIModelProviderType.GENERIC, false);
        String body = "{\"choices\":[{\"message\":{\"content\":\"\","
                + "\"reasoning_content\":\"思考结果\"}}]}";

        assertEquals("思考结果", fixture.provider.parseResponse(body).getContent());
    }

    @Test
    @DisplayName("流式响应累加 delta.content；delta.thinking 仅豆包方言解析")
    void streamParsesThinkingOnlyForDoubao() {
        String stream = "data: {\"choices\":[{\"delta\":{\"thinking\":\"想\"}}]}\n"
                + "data: {\"choices\":[{\"delta\":{\"content\":\"答\"}}]}\n"
                + "data: [DONE]\n";

        assertEquals("答", collectStream(newProvider(AIModelProviderType.GENERIC, false), stream));
        assertEquals("想答", collectStream(newProvider(AIModelProviderType.DOUBAO, true), stream));
    }

    @Test
    @DisplayName("流式解析遇到非法 JSON 行时跳过而不中断")
    void streamSkipsMalformedChunks() {
        String stream = "data: not-json\n"
                + "data: {\"choices\":[{\"delta\":{\"content\":\"ok\"}}]}\n"
                + "data: [DONE]\n";

        assertEquals("ok", collectStream(newProvider(AIModelProviderType.GENERIC, false), stream));
    }

    @Test
    @DisplayName("apiKey / baseUrl / model 缺一即视为不可用")
    void availabilityRequiresAllThreeFields() {
        AIModelProviderRuntimeConfig config = new AIModelProviderRuntimeConfig();
        config.setApiKey("sk");
        config.setBaseUrl("https://x/v1");
        OpenAICompatibleProvider provider = new OpenAICompatibleProvider(
                "id", "n", AIModelProviderType.GENERIC, config, objectMapper);

        assertFalse(provider.isAvailable());

        config.setModel("m");
        assertTrue(provider.isAvailable());
    }

    @Test
    @DisplayName("getName 返回条目 id，便于按条目匹配与日志统计")
    void nameIsEntryId() {
        assertEquals("entry-1", newProvider(AIModelProviderType.GENERIC, false).provider.getName());
    }

    private String collectStream(Fixture fixture, String stream) {
        Buffer buffer = new Buffer();
        buffer.writeUtf8(stream);
        List<String> chunks = new ArrayList<>();
        LLMResponse[] completed = new LLMResponse[1];
        Exception[] error = new Exception[1];

        fixture.provider.parseStreamResponse(buffer, chunks::add, response -> completed[0] = response,
                exception -> error[0] = exception);

        assertNull(error[0], "不应产生解析错误");
        return completed[0] != null ? completed[0].getContent() : String.join("", chunks);
    }
}
// @AI-End y7Gs2 20260929 Claude Code
