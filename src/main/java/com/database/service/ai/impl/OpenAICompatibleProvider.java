package com.database.service.ai.impl;

import com.database.dto.AIModelOptionDTO;
import com.database.dto.ai.LLMConfig;
import com.database.dto.ai.LLMRequest;
import com.database.dto.ai.LLMResponse;
import com.database.dto.ai.Message;
// @AI-Begin Op4aA 20261015 Claude Code
import com.database.dto.ai.ToolCall;
// @AI-End Op4aA 20261015 Claude Code
import com.database.enums.AIModelProviderType;
import com.database.exception.AiServiceException;
import com.database.model.ai.AIModelProviderRuntimeConfig;
import com.database.service.ai.LLMProvider;
import com.database.service.ai.OpenAICompatibleModelsApi;
import com.database.util.OkHttpSslUtils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.BufferedSource;
import org.apache.commons.lang3.StringUtils;

import javax.net.ssl.X509TrustManager;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * 通用 OpenAI 协议 Provider：一个实例对应一条配置条目。
 *
 * <p>与旧版 DeepSeek / 豆包两个类最大的区别是：连接配置在构造时以「快照」注入，不再回调
 * {@code AIModelConfigService.getProviderConfig("<写死的名字>")}。因此同一个类可以承载任意数量的条目，
 * 而厂商差异收敛为一个方言枚举（见 {@link AIModelProviderType}）。
 *
 * <p>本类不是 Spring Bean，由 {@code OpenAICompatibleProviderFactory} 按条目创建。
 */
// @AI-Begin q3Fd7 20260929 Claude Code
@Slf4j
public class OpenAICompatibleProvider implements LLMProvider {

    private final String id;
    private final String name;
    private final AIModelProviderType type;
    private final AIModelProviderRuntimeConfig config;
    private final ObjectMapper objectMapper;

    private volatile OkHttpClient httpClient;
    private volatile int clientFingerprint;

    public OpenAICompatibleProvider(String id, String name, AIModelProviderType type,
                                    AIModelProviderRuntimeConfig config, ObjectMapper objectMapper) {
        this.id = id;
        this.name = StringUtils.defaultIfBlank(name, id);
        this.type = type != null ? type : AIModelProviderType.GENERIC;
        this.config = config != null ? config : new AIModelProviderRuntimeConfig();
        this.objectMapper = objectMapper;
    }

    /** 错误文案里的厂商标签，便于用户定位是哪条配置出了问题 */
    private String label() {
        switch (type) {
            case DOUBAO:
                return "豆包 API";
            case DEEPSEEK:
                return "DeepSeek API";
            default:
                return StringUtils.isNotBlank(name) ? name + " API" : "OpenAI 兼容 API";
        }
    }

    private AIModelProviderRuntimeConfig config() {
        return config;
    }

    private OkHttpClient httpClient() {
        AIModelProviderRuntimeConfig cfg = config();
        int fingerprint = Objects.hash(cfg.getConnectTimeout(), cfg.getReadTimeout(), cfg.getWriteTimeout());
        if (httpClient == null || fingerprint != clientFingerprint) {
            synchronized (this) {
                if (httpClient == null || fingerprint != clientFingerprint) {
                    X509TrustManager trustManager = OkHttpSslUtils.getTrustAllManager();
                    httpClient = new OkHttpClient.Builder()
                            .connectTimeout(cfg.getConnectTimeout(), TimeUnit.MILLISECONDS)
                            .readTimeout(cfg.getReadTimeout(), TimeUnit.MILLISECONDS)
                            .writeTimeout(cfg.getWriteTimeout(), TimeUnit.MILLISECONDS)
                            .retryOnConnectionFailure(true)
                            .sslSocketFactory(OkHttpSslUtils.getTrustAllSslContext().getSocketFactory(), trustManager)
                            .hostnameVerifier((hostname, session) -> true)
                            .build();
                    clientFingerprint = fingerprint;
                }
            }
        }
        return httpClient;
    }

    @Override
    public String getName() {
        return id;
    }

    @Override
    public LLMResponse chat(LLMRequest request) {
        AIModelProviderRuntimeConfig cfg = config();
        Map<String, Object> requestBody = buildRequestBody(request, cfg, false);
        String url = normalizeBaseUrl(cfg.getBaseUrl()) + "/chat/completions";
        Exception lastException = null;
        int maxAttempts = cfg.getRetryCount() > 0 ? cfg.getRetryCount() + 1 : 1;
        for (int attempts = 1; attempts <= maxAttempts; attempts++) {
            try {
                String jsonBody = objectMapper.writeValueAsString(requestBody);
                Request httpRequest = new Request.Builder()
                        .url(url)
                        .header("Authorization", "Bearer " + cfg.getApiKey())
                        .header("Content-Type", "application/json")
                        .post(RequestBody.create(jsonBody, MediaType.parse("application/json")))
                        .build();
                try (Response response = httpClient().newCall(httpRequest).execute()) {
                    if (!response.isSuccessful()) {
                        if (response.code() >= 500 && attempts < maxAttempts) {
                            lastException = new IOException("服务器错误: " + response.code());
                            sleepBackoff(attempts);
                            continue;
                        }
                        throw AiServiceException.providerUnavailable(
                                label() + "调用失败: " + response.code() + " " + response.message());
                    }
                    return parseResponse(response.body().string());
                }
            } catch (AiServiceException e) {
                throw e;
            } catch (Exception e) {
                lastException = e;
                if (attempts >= maxAttempts) {
                    break;
                }
                sleepBackoff(attempts);
            }
        }
        throw AiServiceException.providerUnavailable(
                "调用" + label() + "失败: 已重试" + Math.max(0, maxAttempts - 1) + "次", lastException);
    }

    @Override
    public void chatStream(LLMRequest request, Consumer<String> onChunk, Consumer<LLMResponse> onComplete,
                           Consumer<Exception> onError) {
        try {
            AIModelProviderRuntimeConfig cfg = config();
            Map<String, Object> requestBody = buildRequestBody(request, cfg, true);
            String url = normalizeBaseUrl(cfg.getBaseUrl()) + "/chat/completions";
            String jsonBody = objectMapper.writeValueAsString(requestBody);
            Request httpRequest = new Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer " + cfg.getApiKey())
                    .header("Content-Type", "application/json")
                    .post(RequestBody.create(jsonBody, MediaType.parse("application/json")))
                    .build();
            try (Response response = httpClient().newCall(httpRequest).execute()) {
                if (!response.isSuccessful()) {
                    onError.accept(new RuntimeException(label() + "调用失败: " + response.code()));
                    return;
                }
                ResponseBody responseBody = response.body();
                if (responseBody == null) {
                    onError.accept(new RuntimeException("响应体为空"));
                    return;
                }
                parseStreamResponse(responseBody.source(), onChunk, onComplete, onError);
            }
        } catch (Exception e) {
            onError.accept(e);
        }
    }

    /**
     * 组装请求体。只有豆包方言才带 {@code enable_thinking} —— 该字段是厂商扩展，
     * 发给严格的 OpenAI 兼容服务会被判为非法参数。
     */
    Map<String, Object> buildRequestBody(LLMRequest request, AIModelProviderRuntimeConfig cfg, boolean stream) {
        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("model", cfg.getModel());
        requestBody.put("messages", convertMessages(request.getMessages()));
        requestBody.put("temperature", request.getTemperature() != null ? request.getTemperature() : cfg.getTemperature());
        requestBody.put("max_tokens", request.getMaxTokens() != null ? request.getMaxTokens() : cfg.getMaxTokens());
        if (stream) {
            requestBody.put("stream", true);
        }
        if (type == AIModelProviderType.DOUBAO && cfg.isEnableThinking()) {
            requestBody.put("enable_thinking", true);
        }
        // @AI-Begin Op1uI 20261015 Claude Code
        // Agent 工具调用：携带 tools 定义与选择策略
        if (request.getTools() != null && !request.getTools().isEmpty()) {
            requestBody.put("tools", request.getTools());
            if (request.getToolChoice() != null) {
                requestBody.put("tool_choice", request.getToolChoice());
            }
        }
        // @AI-End Op1uI 20261015 Claude Code
        return requestBody;
    }

    private void sleepBackoff(int attempts) {
        try {
            Thread.sleep(1000L * attempts);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw AiServiceException.providerUnavailable("调用" + label() + "被中断", ie);
        }
    }

    String normalizeBaseUrl(String baseUrl) {
        if (StringUtils.isBlank(baseUrl)) {
            return "";
        }
        return baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    // @AI-Begin Op2oO 20261015 Claude Code
    // 消息序列化：除 role/content 外还需支持 assistant 的 tool_calls 与 role=tool 的关联字段
    private List<Map<String, Object>> convertMessages(List<Message> messages) {
        return messages.stream()
                .map(msg -> {
                    Map<String, Object> map = new HashMap<>();
                    map.put("role", msg.getRole());
                    map.put("content", msg.getContent());
                    if (msg.getToolCalls() != null && !msg.getToolCalls().isEmpty()) {
                        map.put("tool_calls", msg.getToolCalls());
                    }
                    if (msg.getToolCallId() != null) {
                        map.put("tool_call_id", msg.getToolCallId());
                    }
                    if (msg.getName() != null) {
                        map.put("name", msg.getName());
                    }
                    return map;
                })
                .collect(Collectors.toList());
    }
    // @AI-End Op2oO 20261015 Claude Code

    /**
     * 解析非流式响应。{@code content} 为空时回退到 {@code reasoning_content}：
     * 推理模型（DeepSeek-R1、vLLM/Ollama 上的同类模型、豆包思考模式）会把思考过程放在该字段。
     */
    LLMResponse parseResponse(String responseBody) throws IOException {
        JsonNode jsonNode = objectMapper.readTree(responseBody);
        JsonNode choices = jsonNode.get("choices");
        if (choices == null || !choices.isArray() || choices.isEmpty()) {
            throw AiServiceException.providerUnavailable(label() + "响应格式错误: choices为空");
        }
        JsonNode firstChoice = choices.get(0);
        JsonNode message = firstChoice.get("message");
        String content = null;
        if (message != null) {
            JsonNode c = message.get("content");
            if (c != null && !c.isNull()) {
                content = c.asText();
            }
            if (StringUtils.isBlank(content)) {
                JsonNode rc = message.get("reasoning_content");
                if (rc != null && !rc.isNull()) {
                    content = rc.asText();
                }
            }
        }
        JsonNode usage = jsonNode.get("usage");
        LLMResponse response = new LLMResponse();
        response.setContent(content);
        // @AI-Begin Op3pP 20261015 Claude Code
        // 解析结束原因与工具调用（agent 循环据此分发工具）
        if (firstChoice.has("finish_reason") && !firstChoice.get("finish_reason").isNull()) {
            response.setFinishReason(firstChoice.get("finish_reason").asText());
        }
        if (message != null && message.has("tool_calls") && message.get("tool_calls").isArray()) {
            List<ToolCall> toolCalls = new ArrayList<>();
            for (JsonNode tcNode : message.get("tool_calls")) {
                ToolCall toolCall = new ToolCall();
                if (tcNode.has("id")) {
                    toolCall.setId(tcNode.get("id").asText());
                }
                if (tcNode.has("type")) {
                    toolCall.setType(tcNode.get("type").asText());
                }
                JsonNode fn = tcNode.get("function");
                if (fn != null) {
                    ToolCall.Function function = new ToolCall.Function();
                    if (fn.has("name")) {
                        function.setName(fn.get("name").asText());
                    }
                    if (fn.has("arguments") && !fn.get("arguments").isNull()) {
                        function.setArguments(fn.get("arguments").asText());
                    }
                    toolCall.setFunction(function);
                }
                toolCalls.add(toolCall);
            }
            if (!toolCalls.isEmpty()) {
                response.setToolCalls(toolCalls);
            }
        }
        // @AI-End Op3pP 20261015 Claude Code
        if (usage != null) {
            response.setPromptTokens(usage.has("prompt_tokens") ? usage.get("prompt_tokens").asInt() : null);
            response.setCompletionTokens(usage.has("completion_tokens") ? usage.get("completion_tokens").asInt() : null);
            response.setTotalTokens(usage.has("total_tokens") ? usage.get("total_tokens").asInt() : null);
        }
        return response;
    }

    /**
     * 解析 SSE 流式响应。{@code delta.thinking} 是豆包扩展字段，仅豆包方言解析。
     */
    void parseStreamResponse(BufferedSource source, Consumer<String> onChunk,
                             Consumer<LLMResponse> onComplete, Consumer<Exception> onError) {
        try {
            StringBuilder fullContent = new StringBuilder();
            String line;
            while ((line = source.readUtf8Line()) != null) {
                if (line.trim().isEmpty() || !line.startsWith("data: ")) {
                    continue;
                }
                String data = line.substring(6);
                if ("[DONE]".equals(data.trim())) {
                    LLMResponse response = new LLMResponse();
                    response.setContent(fullContent.toString());
                    onComplete.accept(response);
                    return;
                }
                appendDelta(data, fullContent, onChunk);
            }
            if (fullContent.length() > 0) {
                LLMResponse response = new LLMResponse();
                response.setContent(fullContent.toString());
                onComplete.accept(response);
            } else {
                onError.accept(new RuntimeException("流式响应异常结束，未收到任何内容"));
            }
        } catch (IOException e) {
            onError.accept(e);
        }
    }

    private void appendDelta(String data, StringBuilder fullContent, Consumer<String> onChunk) {
        try {
            JsonNode jsonNode = objectMapper.readTree(data);
            JsonNode choices = jsonNode.get("choices");
            if (choices == null || !choices.isArray() || choices.isEmpty()) {
                return;
            }
            JsonNode delta = choices.get(0).get("delta");
            if (delta == null) {
                return;
            }
            if (type == AIModelProviderType.DOUBAO && delta.has("thinking")) {
                appendChunk(delta.get("thinking").asText(), fullContent, onChunk);
            }
            if (delta.has("content")) {
                appendChunk(delta.get("content").asText(), fullContent, onChunk);
            }
        } catch (Exception e) {
            log.warn("解析流式数据失败: {}", data, e);
        }
    }

    private void appendChunk(String chunk, StringBuilder fullContent, Consumer<String> onChunk) {
        if (StringUtils.isNotBlank(chunk)) {
            fullContent.append(chunk);
            onChunk.accept(chunk);
        }
    }

    @Override
    public boolean isAvailable() {
        AIModelProviderRuntimeConfig cfg = config();
        return StringUtils.isNotBlank(cfg.getApiKey())
                && StringUtils.isNotBlank(cfg.getBaseUrl())
                && StringUtils.isNotBlank(cfg.getModel());
    }

    @Override
    public LLMConfig getConfig() {
        AIModelProviderRuntimeConfig cfg = config();
        LLMConfig llmConfig = new LLMConfig();
        llmConfig.setName(id);
        llmConfig.setBaseUrl(cfg.getBaseUrl());
        llmConfig.setModel(cfg.getModel());
        llmConfig.setTemperature(cfg.getTemperature());
        llmConfig.setMaxTokens(cfg.getMaxTokens());
        return llmConfig;
    }

    @Override
    public List<AIModelOptionDTO> listModels(AIModelProviderRuntimeConfig runtimeConfig) {
        return OpenAICompatibleModelsApi.fetchModels(
                runtimeConfig.getBaseUrl(), runtimeConfig.getApiKey(), objectMapper);
    }
}
// @AI-End q3Fd7 20260929 Claude Code
