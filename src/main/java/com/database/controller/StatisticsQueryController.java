package com.database.controller;

import com.database.annotation.RequireRole;
import com.database.dto.StatisticsQueryRequest;
import com.database.dto.StatisticsQueryResult;
import com.database.service.ExportService;
import com.database.service.StatisticsQueryRecordService;
import com.database.service.StatisticsQueryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.validation.Valid;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@RestController
@RequestMapping("/api/statistics-query")
@RequiredArgsConstructor
@Slf4j
public class StatisticsQueryController {
    
    private final StatisticsQueryService statisticsQueryService;
    private final ExportService exportService;
    private final StatisticsQueryRecordService recordService;
    
    // 用于异步处理SSE的线程池
    private final ExecutorService executorService = Executors.newCachedThreadPool();
    
    /**
     * 统计查询接口（流式返回）
     * 使用Server-Sent Events (SSE)实时推送查询结果
     */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public SseEmitter executeQueryStream(
            @Valid @RequestBody StatisticsQueryRequest request,
            HttpServletRequest httpRequest) {
        
        log.info("收到统计查询流式请求: connectionIds={}, sql={}", 
            request.getConnectionIds(), request.getSql());
        
        // 创建SseEmitter，设置超时时间为30分钟（用于长时间查询）
        SseEmitter emitter = new SseEmitter(1800000L);
        
        // 立即发送开始事件
        try {
            Map<String, Object> startData = new HashMap<>();
            startData.put("type", "start");
            startData.put("message", "开始执行统计查询...");
            startData.put("connectionCount", request.getConnectionIds().size());
            log.info("发送开始事件: {}", startData);
            emitter.send(SseEmitter.event()
                .name("message")
                .data(startData, MediaType.APPLICATION_JSON));
            log.info("开始事件发送成功");
        } catch (IOException e) {
            log.error("发送开始事件失败", e);
        }
        
        // 在异步线程中处理查询
        executorService.execute(() -> {
            // 收集所有结果用于保存记录
            final List<StatisticsQueryResult> allResults = Collections.synchronizedList(new ArrayList<>());
            final long[] startTime = {System.currentTimeMillis()};
            final String[] finalStatus = {"SUCCESS"};
            final String[] finalErrorMessage = {null};
            
            try {
                statisticsQueryService.executeQueryStream(
                    request,
                    // onResult: 接收到查询结果时发送
                    result -> {
                        // 收集结果
                        allResults.add(result);
                        
                        // 更新状态
                        if ("FAILED".equals(result.getStatus())) {
                            finalStatus[0] = "FAILED";
                            if (finalErrorMessage[0] == null) {
                                finalErrorMessage[0] = result.getErrorMessage();
                            }
                        }
                        
                        try {
                            Map<String, Object> data = new HashMap<>();
                            data.put("type", "result");
                            data.put("result", result);
                            log.info("发送查询结果: connectionId={}, status={}, records={}", 
                                result.getConnectionId(), result.getStatus(), 
                                result.getRecords() != null ? result.getRecords().size() : 0);
                            emitter.send(SseEmitter.event()
                                .name("message")
                                .data(data, MediaType.APPLICATION_JSON));
                            log.debug("查询结果发送成功: connectionId={}", result.getConnectionId());
                        } catch (IOException e) {
                            log.error("发送查询结果失败: connectionId={}", result.getConnectionId(), e);
                        }
                    },
                    // onError: 错误处理
                    error -> {
                        log.error("统计查询失败", error);
                        finalStatus[0] = "FAILED";
                        finalErrorMessage[0] = error.getMessage();
                        
                        try {
                            Map<String, Object> data = new HashMap<>();
                            data.put("type", "error");
                            data.put("message", error.getMessage());
                            emitter.send(SseEmitter.event()
                                .name("error")
                                .data(data, MediaType.APPLICATION_JSON));
                        } catch (IOException e) {
                            log.error("发送错误消息失败", e);
                        }
                        emitter.completeWithError(error);
                        
                        // 保存失败记录
                        long executionTime = System.currentTimeMillis() - startTime[0];
                        recordService.saveRecord(request, allResults, executionTime, 
                            finalStatus[0], finalErrorMessage[0]);
                    },
                    // onComplete: 完成回调
                    () -> {
                        try {
                            Map<String, Object> data = new HashMap<>();
                            data.put("type", "complete");
                            data.put("message", "所有数据源查询完成");
                            emitter.send(SseEmitter.event()
                                .name("message")
                                .data(data, MediaType.APPLICATION_JSON));
                            
                            emitter.complete();
                            
                            log.info("统计查询完成: connectionIds={}", request.getConnectionIds());
                            
                            // 保存执行记录
                            long executionTime = System.currentTimeMillis() - startTime[0];
                            recordService.saveRecord(request, allResults, executionTime, 
                                finalStatus[0], finalErrorMessage[0]);
                        } catch (IOException e) {
                            log.error("发送完成消息失败", e);
                            emitter.completeWithError(e);
                        }
                    }
                );
            } catch (Exception e) {
                log.error("执行统计查询失败", e);
                finalStatus[0] = "FAILED";
                finalErrorMessage[0] = e.getMessage();
                
                try {
                    Map<String, Object> data = new HashMap<>();
                    data.put("type", "error");
                    data.put("message", e.getMessage());
                    emitter.send(SseEmitter.event()
                        .name("error")
                        .data(data, MediaType.APPLICATION_JSON));
                } catch (IOException ioException) {
                    log.error("发送错误消息失败", ioException);
                }
                emitter.completeWithError(e);
                
                // 保存失败记录
                long executionTime = System.currentTimeMillis() - startTime[0];
                recordService.saveRecord(request, allResults, executionTime, 
                    finalStatus[0], finalErrorMessage[0]);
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
     * 导出统计查询结果为Excel
     */
    @PostMapping("/export/excel")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public void exportAsExcel(
            @Valid @RequestBody StatisticsQueryRequest request,
            HttpServletResponse response) {
        log.info("导出统计查询Excel: connectionIds={}, sql={}", 
            request.getConnectionIds(), request.getSql());
        exportService.exportStatisticsQueryAsExcel(
            request.getConnectionIds(),
            request.getSql(),
            response,
            request.getPageSize() != null ? request.getPageSize() : 1000,
            request.getMaxRows()
        );
    }
    
    /**
     * 导出统计查询结果为INSERT SQL
     */
    @PostMapping("/export/insert-sql")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public void exportAsInsertSql(
            @Valid @RequestBody StatisticsQueryRequest request,
            @RequestParam(required = false, defaultValue = "export_table") String tableName,
            HttpServletResponse response) {
        log.info("导出统计查询INSERT SQL: connectionIds={}, sql={}, tableName={}", 
            request.getConnectionIds(), request.getSql(), tableName);
        exportService.exportStatisticsQueryAsInsertSql(
            request.getConnectionIds(),
            request.getSql(),
            tableName,
            response,
            request.getPageSize() != null ? request.getPageSize() : 1000,
            request.getMaxRows()
        );
    }
}

