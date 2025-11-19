package com.database.controller;

import com.database.common.Result;
import com.database.dto.ai.ChatRequest;
import com.database.dto.ai.ChatResponse;
import com.database.service.ai.ChatService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * AI智能问答Controller
 */
@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
@Slf4j
public class ChatController {
    
    private final ChatService chatService;
    private final ObjectMapper objectMapper;
    
    /**
     * 智能问答接口（同步）
     * 内部使用流式处理收集数据后返回，避免大数据响应时的超时问题
     */
    @PostMapping("/chat")
    public Result<ChatResponse> chat(@Valid @RequestBody ChatRequest request, HttpServletRequest httpRequest) {
        log.info("收到AI问答请求: connectionId={}, question={}", 
            request.getConnectionId(), request.getQuestion());
        
        // 使用流式处理收集数据，避免超时问题
        final ChatResponse[] responseHolder = new ChatResponse[1];
        final Exception[] errorHolder = new Exception[1];
        final StringBuilder contentBuilder = new StringBuilder();
        final Object lock = new Object();
        final boolean[] completed = {false};
        
        // 使用流式处理收集所有数据
        chatService.chatStream(request,
            // onChunk: 收集内容片段
            chunk -> {
                synchronized (lock) {
                    contentBuilder.append(chunk);
                }
            },
            // onComplete: 保存完整响应
            response -> {
                synchronized (lock) {
                    // 确保answer字段包含完整内容
                    if (contentBuilder.length() > 0) {
                        response.setAnswer(contentBuilder.toString());
                    }
                    responseHolder[0] = response;
                    completed[0] = true;
                    lock.notifyAll();
                }
            },
            // onError: 保存错误
            error -> {
                synchronized (lock) {
                    errorHolder[0] = error;
                    completed[0] = true;
                    lock.notifyAll();
                }
            }
        );
        
        // 等待流式处理完成（最多等待5分钟）
        synchronized (lock) {
            long startTime = System.currentTimeMillis();
            long timeout = 300000; // 5分钟超时
            
            while (!completed[0] && (System.currentTimeMillis() - startTime) < timeout) {
                try {
                    lock.wait(1000); // 每1秒检查一次
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    log.error("等待流式响应被中断", e);
                    return Result.error("请求处理被中断");
                }
            }
            
            if (errorHolder[0] != null) {
                log.error("AI问答失败", errorHolder[0]);
                return Result.error(errorHolder[0].getMessage());
            }
            
            if (responseHolder[0] == null) {
                log.error("AI问答超时或未返回响应");
                return Result.error("AI响应超时，请稍后重试或使用流式接口 /api/ai/chat/stream");
            }
            
            log.info("AI问答响应: conversationId={}, isSpecialResponse={}", 
                responseHolder[0].getConversationId(), responseHolder[0].getIsSpecialResponse());
            
            return Result.success(responseHolder[0]);
        }
    }
    
    /**
     * 智能问答接口（流式）
     * 使用Server-Sent Events (SSE)实时推送AI响应
     */
    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(@Valid @RequestBody ChatRequest request, HttpServletRequest httpRequest) {
        log.info("收到AI流式问答请求: connectionId={}, question={}", 
            request.getConnectionId(), request.getQuestion());
        
        // 创建SseEmitter，设置超时时间为5分钟
        SseEmitter emitter = new SseEmitter(300000L);
        
        // 异步处理流式响应
        chatService.chatStream(request,
            // onChunk: 接收到内容片段时发送
            chunk -> {
                try {
                    Map<String, Object> data = new HashMap<>();
                    data.put("type", "chunk");
                    data.put("content", chunk);
                    emitter.send(SseEmitter.event()
                        .name("message")
                        .data(objectMapper.writeValueAsString(data)));
                } catch (IOException e) {
                    log.error("发送流式数据失败", e);
                    emitter.completeWithError(e);
                }
            },
            // onComplete: 完成时发送最终响应
            response -> {
                try {
                    Map<String, Object> data = new HashMap<>();
                    data.put("type", "complete");
                    data.put("conversationId", response.getConversationId());
                    data.put("answer", response.getAnswer());
                    data.put("isSpecialResponse", response.getIsSpecialResponse());
                    data.put("suggestedQuestions", response.getSuggestedQuestions());
                    data.put("relatedTables", response.getRelatedTables());
                    
                    emitter.send(SseEmitter.event()
                        .name("message")
                        .data(objectMapper.writeValueAsString(data)));
                    
                    emitter.complete();
                    
                    log.info("AI流式问答完成: conversationId={}, isSpecialResponse={}", 
                        response.getConversationId(), response.getIsSpecialResponse());
                } catch (IOException e) {
                    log.error("发送完成消息失败", e);
                    emitter.completeWithError(e);
                }
            },
            // onError: 错误处理
            error -> {
                log.error("AI流式问答失败", error);
                try {
                    Map<String, Object> data = new HashMap<>();
                    data.put("type", "error");
                    data.put("message", error.getMessage());
                    emitter.send(SseEmitter.event()
                        .name("error")
                        .data(objectMapper.writeValueAsString(data)));
                } catch (IOException e) {
                    log.error("发送错误消息失败", e);
                }
                emitter.completeWithError(error);
            }
        );
        
        // 设置超时和完成回调
        emitter.onTimeout(() -> {
            log.warn("SSE连接超时");
            emitter.complete();
        });
        
        emitter.onCompletion(() -> {
            log.debug("SSE连接完成");
        });
        
        emitter.onError((ex) -> {
            log.error("SSE连接错误", ex);
        });
        
        return emitter;
    }
}

