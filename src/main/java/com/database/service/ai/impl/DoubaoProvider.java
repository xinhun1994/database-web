package com.database.service.ai.impl;

import com.database.dto.ai.LLMConfig;
import com.database.dto.ai.LLMRequest;
import com.database.dto.ai.LLMResponse;
import com.database.dto.ai.Message;
import com.database.service.ai.LLMProvider;
import com.database.exception.AiServiceException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import okio.BufferedSource;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * 豆包大模型Provider实现
 */
@Service
@Slf4j
public class DoubaoProvider implements LLMProvider {
    
    @Value("${ai.doubao.api-key:}")
    private String apiKey;
    
    @Value("${ai.doubao.base-url:}")
    private String baseUrl;
    
    @Value("${ai.doubao.model:}")
    private String model;
    
    @Value("${ai.doubao.temperature:0.3}")
    private Double temperature;
    
    @Value("${ai.doubao.max-tokens:2000}")
    private Integer maxTokens;
    
    @Value("${ai.doubao.timeout:30000}")
    private Integer timeout;
    
    @Value("${ai.doubao.connect-timeout:10000}")
    private Integer connectTimeout;
    
    @Value("${ai.doubao.read-timeout:120000}")
    private Integer readTimeout;
    
    @Value("${ai.doubao.write-timeout:30000}")
    private Integer writeTimeout;
    
    @Value("${ai.doubao.retry-count:2}")
    private Integer retryCount;
    
    @Value("${ai.doubao.enable-thinking:true}")
    private Boolean enableThinking;
    
    private OkHttpClient httpClient;
    private final ObjectMapper objectMapper;
    
    public DoubaoProvider(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }
    
    @PostConstruct
    public void init() {
        // 如果没有单独配置，使用统一的timeout
        if (connectTimeout == null || connectTimeout <= 0) {
            connectTimeout = timeout;
        }
        if (readTimeout == null || readTimeout <= 0) {
            readTimeout = timeout * 4; // 读取超时默认是连接超时的4倍
        }
        if (writeTimeout == null || writeTimeout <= 0) {
            writeTimeout = timeout;
        }
        
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(connectTimeout, TimeUnit.MILLISECONDS)
            .readTimeout(readTimeout, TimeUnit.MILLISECONDS)
            .writeTimeout(writeTimeout, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true) // 连接失败时自动重试
            .build();
        
        log.info("豆包API客户端初始化: connectTimeout={}ms, readTimeout={}ms, writeTimeout={}ms, retryCount={}, enableThinking={}",
            connectTimeout, readTimeout, writeTimeout, retryCount, enableThinking);
    }
    
    @Override
    public String getName() {
        return "doubao";
    }
    
    @Override
    public LLMResponse chat(LLMRequest request) {
        // 构建请求体
        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("model", model);
        requestBody.put("messages", convertMessages(request.getMessages()));
        requestBody.put("temperature", request.getTemperature() != null ? request.getTemperature() : temperature);
        requestBody.put("max_tokens", request.getMaxTokens() != null ? request.getMaxTokens() : maxTokens);
        // 启用思考模式，让AI展示思考过程
        if (enableThinking != null && enableThinking) {
            requestBody.put("enable_thinking", true);
        }
        
        // 构建HTTP请求
        // 确保baseUrl末尾没有斜杠，避免双斜杠问题
        String normalizedBaseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        String url = normalizedBaseUrl + "/chat/completions";
        
        Exception lastException = null;
        int attempts = 0;
        int maxAttempts = (retryCount != null && retryCount > 0) ? retryCount + 1 : 1;
        
        while (attempts < maxAttempts) {
            attempts++;
            try {
                String jsonBody = objectMapper.writeValueAsString(requestBody);
                
                if (attempts > 1) {
                    log.info("重试调用豆包API: 第{}/{}次尝试, URL={}, Model={}", attempts, maxAttempts, url, model);
                } else {
                    log.debug("调用豆包API: URL={}, Model={}", url, model);
                }
                
                Request httpRequest = new Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .post(RequestBody.create(jsonBody, MediaType.parse("application/json")))
                    .build();
                
                // 发送请求
                try (Response response = httpClient.newCall(httpRequest).execute()) {
                    if (!response.isSuccessful()) {
                        String errorBody = response.body() != null ? response.body().string() : "";
                        log.error("豆包API调用失败: {} {}", response.code(), response.message());
                        log.error("请求URL: {}", url);
                        log.error("请求Model: {}", model);
                        log.error("错误响应: {}", errorBody);
                        
                        // 如果是5xx错误且还有重试机会，则重试
                        if (response.code() >= 500 && attempts < maxAttempts) {
                            log.warn("服务器错误，将重试: code={}", response.code());
                            lastException = new IOException("服务器错误: " + response.code());
                            continue;
                        }
                        
                        throw AiServiceException.providerUnavailable("豆包API调用失败: " + response.code() + " " + response.message());
                    }
                    
                    String responseBody = response.body().string();
                    return parseResponse(responseBody);
                }
                
            } catch (java.net.SocketTimeoutException e) {
                lastException = e;
                if (attempts < maxAttempts) {
                    log.warn("豆包API调用超时，将重试: 第{}/{}次尝试, 错误={}", attempts, maxAttempts, e.getMessage());
                    // 等待一段时间后重试
                    try {
                        Thread.sleep(1000 * attempts); // 递增等待时间
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw AiServiceException.providerUnavailable("调用豆包API被中断", ie);
                    }
                    continue;
                } else {
                    log.error("调用豆包API超时，已重试{}次", attempts - 1, e);
                    throw AiServiceException.providerUnavailable("调用豆包API超时: " + e.getMessage() + " (已重试" + (attempts - 1) + "次)", e);
                }
            } catch (IOException e) {
                lastException = e;
                if (attempts < maxAttempts) {
                    log.warn("豆包API调用失败，将重试: 第{}/{}次尝试, 错误={}", attempts, maxAttempts, e.getMessage());
                    // 等待一段时间后重试
                    try {
                        Thread.sleep(1000 * attempts); // 递增等待时间
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw AiServiceException.providerUnavailable("调用豆包API被中断", ie);
                    }
                    continue;
                } else {
                    log.error("调用豆包API失败，已重试{}次", attempts - 1, e);
                    throw AiServiceException.providerUnavailable("调用豆包API失败: " + e.getMessage() + " (已重试" + (attempts - 1) + "次)", e);
                }
            }
        }
        
        // 如果所有重试都失败了
        throw AiServiceException.providerUnavailable("调用豆包API失败: 已重试" + (maxAttempts - 1) + "次", lastException);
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
        if (choices == null || !choices.isArray() || choices.size() == 0) {
            throw AiServiceException.providerUnavailable("豆包API响应格式错误: choices为空");
        }
        
        String content = choices.get(0).get("message").get("content").asText();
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
    
    @Override
    public void chatStream(LLMRequest request, Consumer<String> onChunk, Consumer<LLMResponse> onComplete, Consumer<Exception> onError) {
        try {
            // 构建请求体
            Map<String, Object> requestBody = new HashMap<>();
            requestBody.put("model", model);
            requestBody.put("messages", convertMessages(request.getMessages()));
            requestBody.put("temperature", request.getTemperature() != null ? request.getTemperature() : temperature);
            requestBody.put("max_tokens", request.getMaxTokens() != null ? request.getMaxTokens() : maxTokens);
            requestBody.put("stream", true); // 启用流式响应
            // 启用思考模式，让AI展示思考过程
            if (enableThinking != null && enableThinking) {
                requestBody.put("enable_thinking", true);
            }
            
            // 构建HTTP请求
            String normalizedBaseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
            String url = normalizedBaseUrl + "/chat/completions";
            String jsonBody = objectMapper.writeValueAsString(requestBody);
            
            log.debug("调用豆包API流式接口: URL={}, Model={}", url, model);
            
            Request httpRequest = new Request.Builder()
                .url(url)
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .post(RequestBody.create(jsonBody, MediaType.parse("application/json")))
                .build();
            
            // 发送请求并处理流式响应
            // 注意：这里使用同步调用，但会在异步线程中执行，不会阻塞主线程
            try (Response response = httpClient.newCall(httpRequest).execute()) {
                if (!response.isSuccessful()) {
                    String errorBody = response.body() != null ? response.body().string() : "";
                    log.error("豆包API流式调用失败: {} {}", response.code(), response.message());
                    log.error("错误响应: {}", errorBody);
                    onError.accept(new RuntimeException("豆包API调用失败: " + response.code() + " " + response.message()));
                    return;
                }
                
                ResponseBody responseBody = response.body();
                if (responseBody == null) {
                    onError.accept(new RuntimeException("响应体为空"));
                    return;
                }
                
                // 解析流式响应，实时处理每个数据块
                // BufferedSource 会实时读取流式数据，不会等待完整响应
                parseStreamResponse(responseBody.source(), onChunk, onComplete, onError);
            }
            
        } catch (Exception e) {
            log.error("调用豆包API流式接口失败", e);
            onError.accept(e);
        }
    }
    
    /**
     * 解析流式响应（Server-Sent Events格式）
     */
    private void parseStreamResponse(BufferedSource source, Consumer<String> onChunk, 
                                     Consumer<LLMResponse> onComplete, Consumer<Exception> onError) {
        try {
            StringBuilder fullContent = new StringBuilder();
            String line;
            
            // 实时读取流式数据，每读取一行就立即处理
            while ((line = source.readUtf8Line()) != null) {
                if (line.trim().isEmpty()) {
                    continue;
                }
                
                // SSE格式: data: {...}
                if (line.startsWith("data: ")) {
                    String data = line.substring(6); // 去掉 "data: " 前缀
                    
                    // 检查是否为结束标记
                    if ("[DONE]".equals(data.trim())) {
                        // 构建完整响应
                        LLMResponse response = new LLMResponse();
                        response.setContent(fullContent.toString());
                        onComplete.accept(response);
                        return;
                    }
                    
                    try {
                        // 解析JSON数据
                        JsonNode jsonNode = objectMapper.readTree(data);
                        JsonNode choices = jsonNode.get("choices");
                        if (choices != null && choices.isArray() && choices.size() > 0) {
                            JsonNode choice = choices.get(0);
                            JsonNode delta = choice.get("delta");
                            if (delta != null) {
                                // 处理思考模式：优先处理 thinking 字段（思考过程）
                                if (delta.has("thinking")) {
                                    String thinking = delta.get("thinking").asText();
                                    if (thinking != null && !thinking.isEmpty()) {
                                        // 思考过程可以单独处理，也可以合并到内容中
                                        // 这里选择合并，让前端能看到思考过程
                                        fullContent.append(thinking);
                                        onChunk.accept(thinking);
                                    }
                                }
                                // 处理正常内容
                                if (delta.has("content")) {
                                    String content = delta.get("content").asText();
                                    if (content != null && !content.isEmpty()) {
                                        fullContent.append(content);
                                        // 立即调用回调，实时推送数据块
                                        onChunk.accept(content);
                                    }
                                }
                            }
                            
                            // 检查是否完成
                            String finishReason = choice.has("finish_reason") ? 
                                choice.get("finish_reason").asText() : null;
                            if (finishReason != null && !finishReason.isEmpty() && !"null".equals(finishReason)) {
                                // 构建完整响应
                                LLMResponse response = new LLMResponse();
                                response.setContent(fullContent.toString());
                                
                                // 解析usage信息（通常在最后一个消息中）
                                JsonNode usage = jsonNode.get("usage");
                                if (usage != null) {
                                    response.setPromptTokens(usage.has("prompt_tokens") ? 
                                        usage.get("prompt_tokens").asInt() : null);
                                    response.setCompletionTokens(usage.has("completion_tokens") ? 
                                        usage.get("completion_tokens").asInt() : null);
                                    response.setTotalTokens(usage.has("total_tokens") ? 
                                        usage.get("total_tokens").asInt() : null);
                                }
                                
                                onComplete.accept(response);
                                return;
                            }
                        }
                    } catch (Exception e) {
                        log.warn("解析流式数据失败: {}", data, e);
                        // 继续处理下一行，不中断流式处理
                    }
                }
            }
            
            // 如果没有收到结束标记，也返回完整内容
            if (fullContent.length() > 0) {
                LLMResponse response = new LLMResponse();
                response.setContent(fullContent.toString());
                onComplete.accept(response);
            } else {
                // 如果没有任何内容，可能是流式响应异常结束
                onError.accept(new RuntimeException("流式响应异常结束，未收到任何内容"));
            }
            
        } catch (IOException e) {
            log.error("读取流式响应失败", e);
            onError.accept(e);
        }
    }
    
    @Override
    public boolean isAvailable() {
        return StringUtils.isNotBlank(apiKey) && StringUtils.isNotBlank(baseUrl) && StringUtils.isNotBlank(model);
    }
    
    @Override
    public LLMConfig getConfig() {
        LLMConfig config = new LLMConfig();
        config.setName("doubao");
        config.setBaseUrl(baseUrl);
        config.setModel(model);
        config.setTemperature(temperature);
        config.setMaxTokens(maxTokens);
        return config;
    }
}

