package com.database.controller;

import com.database.annotation.AIEndpoint;
import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.config.AIConfig;
import com.database.dto.ai.DatabaseInsightsRequest;
import com.database.dto.ai.DatabaseInsightsResponse;
import com.database.service.ai.DatabaseInsightsService;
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
 * 数据库洞察Controller
 */
@RestController
@RequestMapping("/api/ai/database")
@RequiredArgsConstructor
@Slf4j
@RequireRole({"ADMIN", "EXECUTE"})
public class DatabaseInsightsController {
    
    private final DatabaseInsightsService databaseInsightsService;
    private final AIConfig aiConfig;
    
    @PostMapping("/insights")
    @AIEndpoint("DATABASE_INSIGHTS")
    public Result<DatabaseInsightsResponse> insights(@Valid @RequestBody DatabaseInsightsRequest request) {
        if (!aiConfig.isInsightsEnabled()) {
            log.warn("数据库洞察功能已禁用，拒绝请求");
            return Result.error("数据库洞察功能已禁用，请联系管理员");
        }
        
        log.info("收到数据库洞察请求: connectionId={}", request.getConnectionId());
        DatabaseInsightsResponse response = databaseInsightsService.generateInsights(request);
        return Result.success(response);
    }
    
    /**
     * 数据库洞察接口（流式）
     * 使用Server-Sent Events (SSE)实时推送洞察生成进度和结果
     */
    @PostMapping(value = "/insights/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @AIEndpoint("DATABASE_INSIGHTS")
    public SseEmitter insightsStream(@Valid @RequestBody DatabaseInsightsRequest request, HttpServletRequest httpRequest) {
        if (!aiConfig.isInsightsEnabled()) {
            log.warn("数据库洞察功能已禁用，拒绝流式请求");
            SseEmitter emitter = new SseEmitter(1000L);
            try {
                Map<String, Object> data = new HashMap<>();
                data.put("type", "error");
                data.put("message", "数据库洞察功能已禁用，请联系管理员");
                emitter.send(SseEmitter.event()
                    .name("error")
                    .data(data));
            } catch (IOException e) {
                log.error("发送错误消息失败", e);
            }
            emitter.completeWithError(new RuntimeException("AI功能已禁用"));
            return emitter;
        }
        
        log.info("收到数据库洞察流式请求: connectionId={}", request.getConnectionId());
        
        // 创建SseEmitter，设置超时时间为5分钟
        SseEmitter emitter = new SseEmitter(300000L);
        
        // 异步处理流式响应
        databaseInsightsService.generateInsightsStream(request,
            // onProgress: 发送进度信息
            progress -> {
                try {
                    Map<String, Object> data = new HashMap<>();
                    data.put("type", "progress");
                    data.put("message", progress);
                    emitter.send(SseEmitter.event()
                        .name("message")
                        .data(data));
                } catch (IOException e) {
                    log.error("发送进度信息失败", e);
                }
            },
            // onComplete: 完成时发送最终响应
            response -> {
                try {
                    Map<String, Object> data = new HashMap<>();
                    data.put("type", "complete");
                    data.put("response", response);
                    emitter.send(SseEmitter.event()
                        .name("message")
                        .data(data));
                    
                    emitter.complete();
                    
                    log.info("数据库洞察生成完成: connectionId={}", request.getConnectionId());
                } catch (IOException e) {
                    log.error("发送完成消息失败", e);
                    emitter.completeWithError(e);
                }
            },
            // onError: 错误处理
            error -> {
                log.error("数据库洞察生成失败", error);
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


