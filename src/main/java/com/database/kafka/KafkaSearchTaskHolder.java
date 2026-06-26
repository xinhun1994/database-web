package com.database.kafka;

import com.database.dto.kafka.KafkaAsyncSearchStatusDto;
import com.database.dto.kafka.KafkaMessageSearchPageDto;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * 异步消息搜索任务状态（Caffeine TTL 读取 {@code kafka.async-search.cache-ttl-minutes}）。
 */
@Component
// @AI-Begin j4L9m 20260512 @@Qoder
public class KafkaSearchTaskHolder {

    private static final class TaskEntry {
        volatile String status = "RUNNING";
        volatile KafkaMessageSearchPageDto result;
        volatile String errorMessage;
    }

    private final Cache<String, TaskEntry> cache;

    public KafkaSearchTaskHolder(@Value("${kafka.async-search.cache-ttl-minutes:10}") int cacheTtlMinutes) {
        int ttl = Math.max(1, cacheTtlMinutes);
        this.cache = Caffeine.newBuilder()
            .expireAfterWrite(ttl, TimeUnit.MINUTES)
            .build();
    }

    public void begin(String taskId) {
        cache.put(taskId, new TaskEntry());
    }

    public void complete(String taskId, KafkaMessageSearchPageDto result) {
        TaskEntry e = cache.getIfPresent(taskId);
        if (e != null) {
            e.result = result;
            e.status = "COMPLETED";
        }
    }

    public void fail(String taskId, String message) {
        TaskEntry e = cache.getIfPresent(taskId);
        if (e != null) {
            e.status = "FAILED";
            e.errorMessage = message != null ? message : "未知错误";
        }
    }

    public KafkaAsyncSearchStatusDto getStatus(String taskId) {
        TaskEntry e = cache.getIfPresent(taskId);
        if (e == null) {
            return null;
        }
        KafkaAsyncSearchStatusDto dto = new KafkaAsyncSearchStatusDto();
        dto.setStatus(e.status);
        dto.setResult(e.result);
        dto.setErrorMessage(e.errorMessage);
        return dto;
    }
}
// @AI-End j4L9m 20260512 @@Qoder
