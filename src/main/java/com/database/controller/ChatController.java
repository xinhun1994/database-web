package com.database.controller;

import com.database.annotation.AIEndpoint;
import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.config.AIConfig;
import com.database.dto.ai.ChatRequest;
import com.database.dto.ai.ChatResponse;
import com.database.service.ai.ChatService;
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
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.UUID;
import com.database.dto.ai.ChatPollResponse;

/**
 * AI智能问答Controller
 */
@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
@Slf4j
@RequireRole({"ADMIN", "EXECUTE", "QUERY"})
public class ChatController {
    
    private final ChatService chatService;
    private final AIConfig aiConfig;
    // 用于异步处理流式响应的线程池
    private final ExecutorService executorService = Executors.newCachedThreadPool();
    
    // 任务状态存储：taskId -> TaskState
    private static class TaskState {
        String status = "thinking"; // thinking, streaming, complete, error
        StringBuilder content = new StringBuilder();
        ChatResponse response;
        Exception error;
        volatile boolean completed = false;
    }
    private final Map<String, TaskState> taskStates = new ConcurrentHashMap<>();
    
    /**
     * 智能问答接口（同步）
     * 内部使用流式处理收集数据后返回，避免大数据响应时的超时问题
     */
    @PostMapping("/chat")
    @AIEndpoint("CHAT")
    public Result<ChatResponse> chat(@Valid @RequestBody ChatRequest request, HttpServletRequest httpRequest) {
        if (!aiConfig.isChatEnabled()) {
            log.warn("AI对话功能已禁用，拒绝请求");
            return Result.error("AI对话功能已禁用，请联系管理员");
        }
        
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
    @AIEndpoint("CHAT")
    public SseEmitter chatStream(@Valid @RequestBody ChatRequest request, HttpServletRequest httpRequest) {
        if (!aiConfig.isChatEnabled()) {
            log.warn("AI对话功能已禁用，拒绝流式请求");
            SseEmitter emitter = new SseEmitter(1000L);
            try {
                Map<String, Object> data = new HashMap<>();
                data.put("type", "error");
                data.put("message", "AI对话功能已禁用，请联系管理员");
                emitter.send(SseEmitter.event()
                    .name("error")
                    .data(data));
            } catch (IOException e) {
                log.error("发送错误消息失败", e);
            }
            emitter.completeWithError(new RuntimeException("AI功能已禁用"));
            return emitter;
        }
        
        log.info("收到AI流式问答请求: connectionId={}, question={}", 
            request.getConnectionId(), request.getQuestion());
        
        // 创建SseEmitter，设置超时时间为5分钟
        SseEmitter emitter = new SseEmitter(300000L);
        
        // 立即发送"思考中"事件，让前端立即显示思考状态
        try {
            Map<String, Object> thinkingData = new HashMap<>();
            thinkingData.put("type", "thinking");
            thinkingData.put("message", "AI正在思考中...");
            emitter.send(SseEmitter.event()
                .name("message")
                .data(thinkingData));
        } catch (IOException e) {
            log.warn("发送思考中事件失败", e);
        }
        
        // 在异步线程中处理流式响应，避免阻塞主线程
        executorService.execute(() -> {
            try {
                chatService.chatStream(request,
            // onChunk: 接收到内容片段时发送
            chunk -> {
                try {
                    Map<String, Object> data = new HashMap<>();
                    data.put("type", "chunk");
                    data.put("content", chunk);
                    emitter.send(SseEmitter.event()
                        .name("message")
                        .data(data));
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
                        .data(data));
                    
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
                        .data(data));
                } catch (IOException e) {
                    log.error("发送错误消息失败", e);
                }
                emitter.completeWithError(error);
            }
                );
            } catch (Exception e) {
                log.error("流式处理异常", e);
                try {
                    Map<String, Object> data = new HashMap<>();
                    data.put("type", "error");
                    data.put("message", "处理请求时发生异常: " + e.getMessage());
                    emitter.send(SseEmitter.event()
                        .name("error")
                        .data(data));
                } catch (IOException ioException) {
                    log.error("发送异常消息失败", ioException);
                }
                emitter.completeWithError(e);
            }
        });
        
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
    
    /**
     * 启动AI问答任务（轮询方式）
     * 返回任务ID，前端使用此ID进行轮询
     */
    @PostMapping("/chat/poll/start")
    @AIEndpoint("CHAT")
    public Result<Map<String, String>> startChatPoll(@Valid @RequestBody ChatRequest request, HttpServletRequest httpRequest) {
        if (!aiConfig.isChatEnabled()) {
            log.warn("AI对话功能已禁用，拒绝请求");
            return Result.error("AI对话功能已禁用，请联系管理员");
        }
        
        // 生成任务ID
        String taskId = UUID.randomUUID().toString();
        TaskState taskState = new TaskState();
        taskStates.put(taskId, taskState);
        
        log.info("启动AI问答轮询任务: taskId={}, connectionId={}, question={}", 
            taskId, request.getConnectionId(), request.getQuestion());
        
        // 在异步线程中处理流式响应
        executorService.execute(() -> {
            try {
                chatService.chatStream(request,
                    // onChunk: 接收到内容片段时更新状态
                    chunk -> {
                        TaskState state = taskStates.get(taskId);
                        if (state != null) {
                            synchronized (state) {
                                state.status = "streaming";
                                state.content.append(chunk);
                            }
                        }
                    },
                    // onComplete: 完成时更新状态
                    response -> {
                        TaskState state = taskStates.get(taskId);
                        if (state != null) {
                            synchronized (state) {
                                state.status = "complete";
                                state.response = response;
                                state.completed = true;
                            }
                            log.info("AI问答任务完成: taskId={}", taskId);
                        }
                    },
                    // onError: 错误处理
                    error -> {
                        TaskState state = taskStates.get(taskId);
                        if (state != null) {
                            synchronized (state) {
                                state.status = "error";
                                state.error = error;
                                state.completed = true;
                            }
                            log.error("AI问答任务失败: taskId={}", taskId, error);
                        }
                    }
                );
            } catch (Exception e) {
                TaskState state = taskStates.get(taskId);
                if (state != null) {
                    synchronized (state) {
                        state.status = "error";
                        state.error = e;
                        state.completed = true;
                    }
                }
                log.error("处理AI问答任务异常: taskId={}", taskId, e);
            }
        });
        
        Map<String, String> result = new HashMap<>();
        result.put("taskId", taskId);
        return Result.success(result);
    }
    
    /**
     * 轮询获取AI问答进度
     * 前端定期调用此接口获取最新状态和增量内容
     */
    @GetMapping("/chat/poll/{taskId}")
    public Result<ChatPollResponse> pollChatStatus(@PathVariable String taskId) {
        TaskState taskState = taskStates.get(taskId);
        
        if (taskState == null) {
            return Result.error("任务不存在或已过期");
        }
        
        ChatPollResponse response = new ChatPollResponse();
        response.setTaskId(taskId);
        
        synchronized (taskState) {
            response.setStatus(taskState.status);
            response.setCurrentContent(taskState.content.toString());
            response.setCompleted(taskState.completed);
            
            if (taskState.completed) {
                if (taskState.response != null) {
                    response.setResponse(taskState.response);
                }
                if (taskState.error != null) {
                    response.setErrorMessage(taskState.error.getMessage());
                }
                // 任务完成后，延迟一段时间后清理（给前端最后一次轮询的机会）
                executorService.execute(() -> {
                    try {
                        Thread.sleep(5000); // 5秒后清理
                        taskStates.remove(taskId);
                        log.debug("清理任务状态: taskId={}", taskId);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
            }
        }
        
        return Result.success(response);
    }
    
    /**
     * 轮询获取AI问答增量内容（带上次位置）
     * 返回自上次轮询以来的增量内容
     */
    @GetMapping("/chat/poll/{taskId}/incremental")
    public Result<ChatPollResponse> pollChatIncremental(
            @PathVariable String taskId,
            @RequestParam(required = false, defaultValue = "0") Integer lastLength) {
        TaskState taskState = taskStates.get(taskId);
        
        if (taskState == null) {
            return Result.error("任务不存在或已过期");
        }
        
        ChatPollResponse response = new ChatPollResponse();
        response.setTaskId(taskId);
        
        synchronized (taskState) {
            String currentContent = taskState.content.toString();
            response.setStatus(taskState.status);
            response.setCurrentContent(currentContent);
            response.setCompleted(taskState.completed);
            
            // 计算增量内容
            if (currentContent.length() > lastLength) {
                String incremental = currentContent.substring(lastLength);
                response.setIncrementalContent(incremental);
            } else {
                response.setIncrementalContent("");
            }
            
            if (taskState.completed) {
                if (taskState.response != null) {
                    response.setResponse(taskState.response);
                }
                if (taskState.error != null) {
                    response.setErrorMessage(taskState.error.getMessage());
                }
                // 任务完成后清理
                executorService.execute(() -> {
                    try {
                        Thread.sleep(5000);
                        taskStates.remove(taskId);
                        log.debug("清理任务状态: taskId={}", taskId);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
            }
        }
        
        return Result.success(response);
    }
}

