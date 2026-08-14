package com.database.service.ai.impl;

import com.database.dto.AIModelOptionDTO;
import com.database.dto.ai.LLMConfig;
import com.database.dto.ai.LLMRequest;
import com.database.dto.ai.LLMResponse;
import com.database.dto.ai.Message;
import com.database.exception.AiServiceException;
import com.database.model.ai.AIModelProviderRuntimeConfig;
import com.database.service.AIModelConfigService;
import com.database.service.ai.LLMProvider;
import com.database.service.ai.OpenAICompatibleModelsApi;
import com.database.service.impl.AIModelConfigServiceImpl;
import com.database.util.OkHttpSslUtils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import okio.BufferedSource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import javax.net.ssl.X509TrustManager;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Collectors;

@Service
@Slf4j
public class DoubaoProvider implements LLMProvider {

    private final AIModelConfigService aiModelConfigService;
    private final ObjectMapper objectMapper;

    public DoubaoProvider(@Lazy AIModelConfigService aiModelConfigService, ObjectMapper objectMapper) {
        this.aiModelConfigService = aiModelConfigService;
        this.objectMapper = objectMapper;
    }

    private volatile OkHttpClient httpClient;
    private volatile int clientFingerprint;

    @EventListener
    public void onConfigChanged(AIModelConfigServiceImpl.AIModelConfigChangedEvent event) {
        synchronized (this) {
            httpClient = null;
            clientFingerprint = 0;
        }
    }

    private AIModelProviderRuntimeConfig config() {
        return aiModelConfigService.getProviderConfig("doubao");
    }

    private OkHttpClient httpClient() {
        AIModelProviderRuntimeConfig cfg = config();
        int fingerprint = Objects.hash(cfg.getConnectTimeout(), cfg.getReadTimeout(), cfg.getWriteTimeout());
        if (httpClient == null || fingerprint != clientFingerprint) {
            synchronized (this) {
                if (httpClient == null || fingerprint != clientFingerprint) {
                    // @AI-Begin R5tYw 20260707 Claude
                    X509TrustManager trustManager = OkHttpSslUtils.getTrustAllManager();
                    httpClient = new OkHttpClient.Builder()
                            .connectTimeout(cfg.getConnectTimeout(), TimeUnit.MILLISECONDS)
                            .readTimeout(cfg.getReadTimeout(), TimeUnit.MILLISECONDS)
                            .writeTimeout(cfg.getWriteTimeout(), TimeUnit.MILLISECONDS)
                            .retryOnConnectionFailure(true)
                            .sslSocketFactory(OkHttpSslUtils.getTrustAllSslContext().getSocketFactory(), trustManager)
                            .hostnameVerifier((hostname, session) -> true)
                            .build();
                    // @AI-End R5tYw 20260707 Claude
                    clientFingerprint = fingerprint;
                }
            }
        }
        return httpClient;
    }

    @Override
    public String getName() {
        return "doubao";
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
                                "豆包API调用失败: " + response.code() + " " + response.message());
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
                "调用豆包API失败: 已重试" + Math.max(0, maxAttempts - 1) + "次", lastException);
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
                    onError.accept(new RuntimeException("豆包API调用失败: " + response.code()));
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

    private Map<String, Object> buildRequestBody(LLMRequest request, AIModelProviderRuntimeConfig cfg, boolean stream) {
        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("model", cfg.getModel());
        requestBody.put("messages", convertMessages(request.getMessages()));
        requestBody.put("temperature", request.getTemperature() != null ? request.getTemperature() : cfg.getTemperature());
        requestBody.put("max_tokens", request.getMaxTokens() != null ? request.getMaxTokens() : cfg.getMaxTokens());
        if (stream) {
            requestBody.put("stream", true);
        }
        if (cfg.isEnableThinking()) {
            requestBody.put("enable_thinking", true);
        }
        return requestBody;
    }

    private void sleepBackoff(int attempts) {
        try {
            Thread.sleep(1000L * attempts);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw AiServiceException.providerUnavailable("调用豆包API被中断", ie);
        }
    }

    private String normalizeBaseUrl(String baseUrl) {
        if (StringUtils.isBlank(baseUrl)) {
            return "";
        }
        return baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    private List<Map<String, String>> convertMessages(List<Message> messages) {
        return messages.stream()
                .map(msg -> {
                    Map<String, String> map = new HashMap<>();
                    map.put("role", msg.getRole());
                    map.put("content", msg.getContent());
                    return map;
                })
                .collect(Collectors.toList());
    }

    private LLMResponse parseResponse(String responseBody) throws IOException {
        JsonNode jsonNode = objectMapper.readTree(responseBody);
        JsonNode choices = jsonNode.get("choices");
        if (choices == null || !choices.isArray() || choices.isEmpty()) {
            throw AiServiceException.providerUnavailable("豆包API响应格式错误: choices为空");
        }
        // @AI-Begin Db2cD 20260814 Claude
        // 思考模式下（enable_thinking=true）豆包把思考过程放在 reasoning_content，content 可能为空；此时回退到 reasoning_content，避免返回空内容
        JsonNode message = choices.get(0).get("message");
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
        // @AI-End Db2cD 20260814 Claude
        JsonNode usage = jsonNode.get("usage");
        LLMResponse response = new LLMResponse();
        response.setContent(content);
        if (usage != null) {
            response.setPromptTokens(usage.has("prompt_tokens") ? usage.get("prompt_tokens").asInt() : null);
            response.setCompletionTokens(usage.has("completion_tokens") ? usage.get("completion_tokens").asInt() : null);
            response.setTotalTokens(usage.has("total_tokens") ? usage.get("total_tokens").asInt() : null);
        }
        return response;
    }

    private void parseStreamResponse(BufferedSource source, Consumer<String> onChunk,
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
                try {
                    JsonNode jsonNode = objectMapper.readTree(data);
                    JsonNode choices = jsonNode.get("choices");
                    if (choices != null && choices.isArray() && !choices.isEmpty()) {
                        JsonNode delta = choices.get(0).get("delta");
                        if (delta != null) {
                            if (delta.has("thinking")) {
                                String thinking = delta.get("thinking").asText();
                                if (StringUtils.isNotBlank(thinking)) {
                                    fullContent.append(thinking);
                                    onChunk.accept(thinking);
                                }
                            }
                            if (delta.has("content")) {
                                String content = delta.get("content").asText();
                                if (StringUtils.isNotBlank(content)) {
                                    fullContent.append(content);
                                    onChunk.accept(content);
                                }
                            }
                        }
                    }
                } catch (Exception e) {
                    log.warn("解析流式数据失败: {}", data, e);
                }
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
        LLMConfig config = new LLMConfig();
        config.setName("doubao");
        config.setBaseUrl(cfg.getBaseUrl());
        config.setModel(cfg.getModel());
        config.setTemperature(cfg.getTemperature());
        config.setMaxTokens(cfg.getMaxTokens());
        return config;
    }

    @Override
    public List<AIModelOptionDTO> listModels(AIModelProviderRuntimeConfig cfg) {
        return OpenAICompatibleModelsApi.fetchModels(cfg.getBaseUrl(), cfg.getApiKey(), objectMapper);
    }
}
