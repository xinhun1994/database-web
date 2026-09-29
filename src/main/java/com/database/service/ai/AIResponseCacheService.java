package com.database.service.ai;

import com.database.config.AIConfig;
// @AI-Begin y4Dp9 20260929 Claude Code
import com.database.service.AIModelConfigService;
// @AI-End y4Dp9 20260929 Claude Code
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * AI 响应缓存（适用于 SQL 生成、SQL 优化等幂等请求）。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AIResponseCacheService {

    private final AIConfig aiConfig;
    private final ObjectMapper objectMapper;
    // @AI-Begin y4Dp9 20260929 Claude Code
    private final AIModelConfigService aiModelConfigService;
    // @AI-End y4Dp9 20260929 Claude Code

    private Cache<String, String> cache;

    @PostConstruct
    void initCache() {
        cache = Caffeine.newBuilder()
                .maximumSize(Math.max(1, aiConfig.getCacheMaxSize()))
                .expireAfterWrite(Math.max(60, aiConfig.getCacheTtlSeconds()), TimeUnit.SECONDS)
                .build();
    }

    public <T> Optional<T> get(String cacheType, Object request, Class<T> responseClass) {
        if (!aiConfig.isCacheEnabled()) {
            return Optional.empty();
        }
        String key = buildKey(cacheType, request);
        String json = cache.getIfPresent(key);
        if (json == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(json, responseClass));
        } catch (Exception e) {
            log.debug("AI 缓存反序列化失败，忽略: {}", e.getMessage());
            cache.invalidate(key);
            return Optional.empty();
        }
    }

    public void put(String cacheType, Object request, Object response) {
        if (!aiConfig.isCacheEnabled() || response == null) {
            return;
        }
        try {
            String key = buildKey(cacheType, request);
            cache.put(key, objectMapper.writeValueAsString(response));
        } catch (Exception e) {
            log.debug("AI 缓存写入失败: {}", e.getMessage());
        }
    }

    private String buildKey(String cacheType, Object request) {
        try {
            // @AI-Begin y4Dp9 20260929 Claude Code
            // key 必须含默认 Provider：切换模型后旧模型的缓存结果不可复用
            String raw = cacheType + ":" + aiModelConfigService.getDefaultProvider()
                    + ":" + objectMapper.writeValueAsString(request);
            // @AI-End y4Dp9 20260929 Claude Code
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (Exception e) {
            return cacheType + ":" + String.valueOf(request.hashCode());
        }
    }
}
