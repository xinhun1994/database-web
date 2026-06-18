package com.database.service.ai;

import com.database.config.AIConfig;
import com.database.exception.AiServiceException;
import com.database.model.AIRequestLog;
import com.database.repository.AIRequestLogRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * AI 治理能力：速率限制、请求日志。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AIGovernanceService {

    private final AIConfig aiConfig;
    private final AIRequestLogRepository aiRequestLogRepository;
    private final ObjectMapper objectMapper;

    private Cache<String, AtomicInteger> minuteCounter;
    private Cache<String, AtomicInteger> dayCounter;

    @PostConstruct
    void initRateLimitCaches() {
        minuteCounter = Caffeine.newBuilder()
                .expireAfterWrite(1, TimeUnit.MINUTES)
                .maximumSize(10_000)
                .build();
        dayCounter = Caffeine.newBuilder()
                .expireAfterWrite(1, TimeUnit.DAYS)
                .maximumSize(10_000)
                .build();
    }

    public void checkRateLimit() {
        if (!aiConfig.isRateLimitingEnabled()) {
            return;
        }
        String userKey = resolveUsername();
        if (StringUtils.isBlank(userKey)) {
            userKey = "anonymous";
        }

        AtomicInteger minuteCount = minuteCounter.get(userKey, key -> new AtomicInteger(0));
        if (minuteCount.incrementAndGet() > aiConfig.getMaxRequestsPerMinute()) {
            throw AiServiceException.rateLimitExceeded(
                    "AI 请求过于频繁，每分钟最多 " + aiConfig.getMaxRequestsPerMinute() + " 次，请稍后再试");
        }

        String dayKey = userKey + ":" + LocalDate.now();
        AtomicInteger dailyCount = dayCounter.get(dayKey, key -> new AtomicInteger(0));
        if (dailyCount.incrementAndGet() > aiConfig.getMaxRequestsPerDay()) {
            throw AiServiceException.rateLimitExceeded(
                    "AI 请求已达今日上限（" + aiConfig.getMaxRequestsPerDay() + " 次）");
        }
    }

    public void logRequest(String requestType, Object requestBody, Object responseBody,
                           String provider, long responseTimeMs, boolean success, String errorMessage) {
        try {
            AIRequestLog logEntry = new AIRequestLog();
            logEntry.setUsername(resolveUsername());
            logEntry.setRequestType(requestType);
            logEntry.setRequestBody(truncate(toJson(requestBody)));
            if (success) {
                logEntry.setResponseBody(truncate(toJson(responseBody)));
            } else {
                logEntry.setResponseBody(truncate(errorMessage));
            }
            logEntry.setProvider(provider);
            logEntry.setResponseTime(responseTimeMs);
            logEntry.setCreatedAt(LocalDateTime.now());
            aiRequestLogRepository.save(logEntry);
        } catch (Exception e) {
            log.warn("写入 AI 请求日志失败: {}", e.getMessage());
        }
    }

    private String resolveUsername() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return null;
        }
        return authentication.getName();
    }

    private String toJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return String.valueOf(value);
        }
    }

    private String truncate(String text) {
        if (text == null) {
            return null;
        }
        int max = 4000;
        return text.length() <= max ? text : text.substring(0, max) + "...[truncated]";
    }
}
