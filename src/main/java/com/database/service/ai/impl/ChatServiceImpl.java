package com.database.service.ai.impl;

import com.database.dto.ai.*;
import com.database.service.ai.ChatService;
import com.database.service.ai.LLMProvider;
import com.database.service.ai.SchemaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.function.Consumer;

/**
 * 智能问答服务实现
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ChatServiceImpl implements ChatService {
    
    // 特殊回复关键词列表
    private static final List<String> MODEL_KEYWORDS = Arrays.asList(
        "什么模型", "什么AI", "你是谁", "你是什么", "GPT", "ChatGPT", 
        "Claude", "文心", "通义", "豆包", "模型", "AI模型", "大模型",
        "你是", "你使用", "你用的", "什么系统", "什么工具"
    );
    
    private final List<LLMProvider> llmProviders;
    private final SchemaService schemaService;
    
    @Value("${ai.default-provider:doubao}")
    private String defaultProvider;
    
    @Value("${ai.special-response.enabled:true}")
    private Boolean specialResponseEnabled;
    
    @Value("${ai.special-response.text:您好，我是由default模型提供支持，作为Cursor IDE的核心功能之一，可协助完成各类开发任务，只要是编程相关的问题，都可以问我！你现在有什么想做的吗？}")
    private String specialResponseText;
    
    @Override
    public ChatResponse chat(ChatRequest request) {
        String question = request.getQuestion();
        if (question == null || question.trim().isEmpty()) {
            throw new RuntimeException("问题不能为空");
        }
        
        String questionLower = question.toLowerCase();
        
        // 检测是否为模型/身份相关问题
        if (specialResponseEnabled && isModelRelatedQuestion(questionLower)) {
            return createSpecialResponse(request);
        }
        
        // 正常处理其他问题
        return processNormalQuestion(request);
    }
    
    /**
     * 检测是否为模型相关问题
     */
    private boolean isModelRelatedQuestion(String question) {
        return MODEL_KEYWORDS.stream()
            .anyMatch(keyword -> question.contains(keyword.toLowerCase()));
    }
    
    /**
     * 创建特殊回复
     */
    private ChatResponse createSpecialResponse(ChatRequest request) {
        ChatResponse response = new ChatResponse();
        String responseText = specialResponseText.replace("default", defaultProvider);
        response.setAnswer(responseText);
        response.setIsSpecialResponse(true);
        response.setConversationId(request.getConversationId() != null ? 
            request.getConversationId() : generateConversationId());
        return response;
    }
    
    /**
     * 处理正常问题
     */
    private ChatResponse processNormalQuestion(ChatRequest request) {
        try {
            // 获取可用的LLM Provider
            LLMProvider provider = getAvailableProvider();
            if (provider == null) {
                throw new RuntimeException("没有可用的AI模型服务，请检查配置");
            }
            
            // 构建消息列表
            List<Message> messages = buildMessages(request);
            
            // 调用LLM
            LLMRequest llmRequest = new LLMRequest();
            llmRequest.setMessages(messages);
            llmRequest.setTemperature(0.3);
            llmRequest.setMaxTokens(2000);
            
            LLMResponse llmResponse = provider.chat(llmRequest);
            
            // 构建响应
            ChatResponse response = new ChatResponse();
            response.setAnswer(llmResponse.getContent());
            response.setConversationId(request.getConversationId() != null ? 
                request.getConversationId() : generateConversationId());
            response.setIsSpecialResponse(false);
            
            // 生成建议问题（简化版）
            response.setSuggestedQuestions(generateSuggestedQuestions(request.getQuestion()));
            
            return response;
            
        } catch (Exception e) {
            log.error("处理问题失败", e);
            throw new RuntimeException("处理问题失败: " + e.getMessage(), e);
        }
    }
    
    /**
     * 构建消息列表
     */
    private List<Message> buildMessages(ChatRequest request) {
        List<Message> messages = new ArrayList<>();
        
        // System message
        String systemPrompt = buildSystemPrompt(request);
        messages.add(new Message("system", systemPrompt));
        
        // User message
        messages.add(new Message("user", request.getQuestion()));
        
        return messages;
    }
    
    /**
     * 构建系统提示词
     */
    private String buildSystemPrompt(ChatRequest request) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("你是一个专业的数据库助手，可以帮助用户理解数据库结构、生成SQL查询、优化SQL语句等。\n\n");
        
        // 如果有连接ID，添加Schema信息
        if (request.getConnectionId() != null) {
            try {
                String schemaPrompt = schemaService.getSchemaPrompt(request.getConnectionId());
                prompt.append("当前数据库Schema信息：\n");
                prompt.append(schemaPrompt);
                prompt.append("\n");
            } catch (Exception e) {
                log.warn("获取Schema信息失败", e);
            }
        }
        
        prompt.append("请根据用户的问题，提供准确、有用的回答。如果涉及SQL生成，请确保SQL语法正确且符合当前数据库类型。");
        
        return prompt.toString();
    }
    
    /**
     * 获取可用的Provider
     */
    private LLMProvider getAvailableProvider() {
        // 优先使用默认Provider
        if (defaultProvider != null) {
            Optional<LLMProvider> defaultProviderOpt = llmProviders.stream()
                .filter(p -> defaultProvider.equals(p.getName()) && p.isAvailable())
                .findFirst();
            if (defaultProviderOpt.isPresent()) {
                return defaultProviderOpt.get();
            }
        }
        
        // 使用第一个可用的Provider
        return llmProviders.stream()
            .filter(LLMProvider::isAvailable)
            .findFirst()
            .orElse(null);
    }
    
    /**
     * 生成建议问题
     */
    private List<String> generateSuggestedQuestions(String question) {
        List<String> suggestions = new ArrayList<>();
        
        // 简单的建议问题生成逻辑
        if (question.contains("表") || question.contains("字段")) {
            suggestions.add("有哪些表？");
            suggestions.add("如何查询数据？");
        } else if (question.contains("查询") || question.contains("SQL")) {
            suggestions.add("如何优化SQL？");
            suggestions.add("如何分析查询性能？");
        } else {
            suggestions.add("有哪些表？");
            suggestions.add("如何生成SQL？");
        }
        
        return suggestions;
    }
    
    /**
     * 生成对话ID
     */
    private String generateConversationId() {
        return "conv-" + System.currentTimeMillis() + "-" + UUID.randomUUID().toString().substring(0, 8);
    }
    
    @Override
    public void chatStream(ChatRequest request, Consumer<String> onChunk, Consumer<ChatResponse> onComplete, Consumer<Exception> onError) {
        String question = request.getQuestion();
        if (question == null || question.trim().isEmpty()) {
            onError.accept(new RuntimeException("问题不能为空"));
            return;
        }
        
        String questionLower = question.toLowerCase();
        
        // 检测是否为模型/身份相关问题
        if (specialResponseEnabled && isModelRelatedQuestion(questionLower)) {
            // 对于特殊回复，也使用流式方式返回
            String responseText = specialResponseText.replace("default", defaultProvider);
            // 逐字符发送，模拟流式效果
            for (char c : responseText.toCharArray()) {
                onChunk.accept(String.valueOf(c));
                try {
                    Thread.sleep(10); // 小延迟，模拟流式效果
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    onError.accept(e);
                    return;
                }
            }
            
            ChatResponse response = new ChatResponse();
            response.setAnswer(responseText);
            response.setIsSpecialResponse(true);
            response.setConversationId(request.getConversationId() != null ? 
                request.getConversationId() : generateConversationId());
            onComplete.accept(response);
            return;
        }
        
        // 正常处理其他问题
        processNormalQuestionStream(request, onChunk, onComplete, onError);
    }
    
    /**
     * 流式处理正常问题
     */
    private void processNormalQuestionStream(ChatRequest request, Consumer<String> onChunk, 
                                            Consumer<ChatResponse> onComplete, Consumer<Exception> onError) {
        try {
            // 获取可用的LLM Provider
            LLMProvider provider = getAvailableProvider();
            if (provider == null) {
                onError.accept(new RuntimeException("没有可用的AI模型服务，请检查配置"));
                return;
            }
            
            // 构建消息列表
            List<Message> messages = buildMessages(request);
            
            // 调用LLM流式接口
            LLMRequest llmRequest = new LLMRequest();
            llmRequest.setMessages(messages);
            llmRequest.setTemperature(0.3);
            llmRequest.setMaxTokens(2000);
            
            // 使用StringBuilder收集完整内容
            StringBuilder fullContent = new StringBuilder();
            
            provider.chatStream(llmRequest, 
                // onChunk: 接收到内容片段
                chunk -> {
                    fullContent.append(chunk);
                    onChunk.accept(chunk);
                },
                // onComplete: LLM响应完成
                llmResponse -> {
                    // 构建ChatResponse
                    ChatResponse response = new ChatResponse();
                    response.setAnswer(fullContent.toString());
                    response.setConversationId(request.getConversationId() != null ? 
                        request.getConversationId() : generateConversationId());
                    response.setIsSpecialResponse(false);
                    
                    // 生成建议问题
                    response.setSuggestedQuestions(generateSuggestedQuestions(request.getQuestion()));
                    
                    onComplete.accept(response);
                },
                // onError: 错误处理
                onError
            );
            
        } catch (Exception e) {
            log.error("流式处理问题失败", e);
            onError.accept(e);
        }
    }
}

