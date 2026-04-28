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
 * DeepSeek大模型Provider实现
 */
@Service
@Slf4j
public class DeepseekProvider implements LLMProvider {
    
    @Value("${ai.deepseek.api-key:}")
    private String apiKey;
    
    @Value("${ai.deepseek.base-url:}")
    private String baseUrl;
    
    @Value("${ai.deepseek.model:}")
    private String model;
    
    @Value("${ai.deepseek.temperature:0.3}")
    private Double temperature;
    
    @Value("${ai.deepseek.max-tokens:2000}")
    private Integer maxTokens;
    
    @Value("${ai.deepseek.timeout:30000}")
    private Integer timeout;
    
    @Value("${ai.deepseek.connect-timeout:10000}")
    private Integer connectTimeout;
    
    @Value("${ai.deepseek.read-timeout:120000}")
    private Integer readTimeout;
    
    @Value("${ai.deepseek.write-timeout:30000}")
    private Integer writeTimeout;
    
    @Value("${ai.deepseek.retry-count:2}")
    private Integer retryCount;

    private OkHttpClient httpClient;
    private final ObjectMapper objectMapper;
    
    public DeepseekProvider(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }
    
    @PostConstruct
    public void init() {
        if (connectTimeout == null || connectTimeout <= 0) {
            connectTimeout = timeout;
        }
        if (readTimeout == null || readTimeout <= 0) {
            readTimeout = timeout * 4;
        }
        if (writeTimeout == null || writeTimeout <= 0) {
            writeTimeout = timeout;
        }
        
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(connectTimeout, TimeUnit.MILLISECONDS)
            .readTimeout(readTimeout, TimeUnit.MILLISECONDS)
            .writeTimeout(writeTimeout, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
            .build();
        
        log.info("DeepSeek API客户端初始化: connectTimeout={}ms, readTimeout={}ms, writeTimeout={}ms, retryCount={}",
            connectTimeout, readTimeout, writeTimeout, retryCount);
    }
    
    @Override
    public String getName() {
        return "deepseek";
    }
    
    @Override
    public LLMResponse chat(LLMRequest request) {
        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("model", model);
        requestBody.put("messages", convertMessages(request.getMessages()));
        requestBody.put("temperature", request.getTemperature() != null ? request.getTemperature() : temperature);
        requestBody.put("max_tokens", request.getMaxTokens() != null ? request.getMaxTokens() : maxTokens);
        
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
                    log.info("重试调用DeepSeek API: 第{}/{}次尝试, URL={}, Model={}", attempts, maxAttempts, url, model);
                } else {
                    log.debug("调用DeepSeek API: URL={}, Model={}", url, model);
                }
                
                Request httpRequest = new Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .post(RequestBody.create(jsonBody, MediaType.parse("application/json")))
                    .build();
                
                try (Response response = httpClient.newCall(httpRequest).execute()) {
                    if (!response.isSuccessful()) {
                        String errorBody = response.body() != null ? response.body().string() : "";
                        log.error("DeepSeek API调用失败: {} {}", response.code(), response.message());
                        log.error("错误响应: {}", errorBody);
                        
                        if (response.code() >= 500 && attempts < maxAttempts) {
                            log.warn("服务器错误，将重试: code={}", response.code());
                            lastException = new IOException("服务器错误: " + response.code());
                            continue;
                        }
                        
                        throw AiServiceException.providerUnavailable("DeepSeek API调用失败: " + response.code() + " " + response.message());
                    }
                    
                    String responseBody = response.body().string();
                    return parseResponse(responseBody);
                }
                
            } catch (java.net.SocketTimeoutException e) {
                lastException = e;
                if (attempts < maxAttempts) {
                    log.warn("DeepSeek API调用超时，将重试: 第{}/{}次尝试, 错误={}", attempts, maxAttempts, e.getMessage());
                    try {
                        Thread.sleep(1000 * attempts);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw AiServiceException.providerUnavailable("调用DeepSeek API被中断", ie);
                    }
                    continue;
                } else {
                    log.error("调用DeepSeek API超时，已重试{}次", attempts - 1, e);
                    throw AiServiceException.providerUnavailable("调用DeepSeek API超时: " + e.getMessage() + " (已重试" + (attempts - 1) + "次)", e);
                }
            } catch (IOException e) {
                lastException = e;
                if (attempts < maxAttempts) {
                    log.warn("DeepSeek API调用失败，将重试: 第{}/{}次尝试, 错误={}", attempts, maxAttempts, e.getMessage());
                    try {
                        Thread.sleep(1000 * attempts);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw AiServiceException.providerUnavailable("调用DeepSeek API被中断", ie);
                    }
                    continue;
                } else {
                    log.error("调用DeepSeek API失败，已重试{}次", attempts - 1, e);
                    throw AiServiceException.providerUnavailable("调用DeepSeek API失败: " + e.getMessage() + " (已重试" + (attempts - 1) + "次)", e);
                }
            }
        }
        
        throw AiServiceException.providerUnavailable("调用DeepSeek API失败: 已重试" + (maxAttempts - 1) + "次", lastException);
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
            throw AiServiceException.providerUnavailable("DeepSeek API响应格式错误: choices为空");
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
            Map<String, Object> requestBody = new HashMap<>();
            requestBody.put("model", model);
            requestBody.put("messages", convertMessages(request.getMessages()));
            requestBody.put("temperature", request.getTemperature() != null ? request.getTemperature() : temperature);
            requestBody.put("max_tokens", request.getMaxTokens() != null ? request.getMaxTokens() : maxTokens);
            requestBody.put("stream", true);
            
            String normalizedBaseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
            String url = normalizedBaseUrl + "/chat/completions";
            String jsonBody = objectMapper.writeValueAsString(requestBody);
            
            log.debug("调用DeepSeek API流式接口: URL={}, Model={}", url, model);
            
            Request httpRequest = new Request.Builder()
                .url(url)
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .post(RequestBody.create(jsonBody, MediaType.parse("application/json")))
                .build();
            
            try (Response response = httpClient.newCall(httpRequest).execute()) {
                if (!response.isSuccessful()) {
                    String errorBody = response.body() != null ? response.body().string() : "";
                    log.error("DeepSeek API流式调用失败: {} {}", response.code(), response.message());
                    log.error("错误响应: {}", errorBody);
                    onError.accept(new RuntimeException("DeepSeek API调用失败: " + response.code() + " " + response.message()));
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
            log.error("调用DeepSeek API流式接口失败", e);
            onError.accept(e);
        }
    }
    
    private void parseStreamResponse(BufferedSource source, Consumer<String> onChunk,
                                     Consumer<LLMResponse> onComplete, Consumer<Exception> onError) {
        try {
            StringBuilder fullContent = new StringBuilder();
            String line;
            
            while ((line = source.readUtf8Line()) != null) {
                if (line.trim().isEmpty()) {
                    continue;
                }
                
                if (line.startsWith("data: ")) {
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
                        if (choices != null && choices.isArray() && choices.size() > 0) {
                            JsonNode choice = choices.get(0);
                            JsonNode delta = choice.get("delta");
                            if (delta != null && delta.has("content")) {
                                String content = delta.get("content").asText();
                                if (content != null && !content.isEmpty()) {
                                    fullContent.append(content);
                                    onChunk.accept(content);
                                }
                            }
                            
                            String finishReason = choice.has("finish_reason") ?
                                choice.get("finish_reason").asText() : null;
                            if (finishReason != null && !finishReason.isEmpty() && !"null".equals(finishReason)) {
                                LLMResponse response = new LLMResponse();
                                response.setContent(fullContent.toString());
                                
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
                    }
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
        config.setName("deepseek");
        config.setBaseUrl(baseUrl);
        config.setModel(model);
        config.setTemperature(temperature);
        config.setMaxTokens(maxTokens);
        return config;
    }
}
