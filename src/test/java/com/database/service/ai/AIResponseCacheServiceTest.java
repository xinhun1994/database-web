package com.database.service.ai;

import com.database.config.AIConfig;
import com.database.service.AIModelConfigService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// @AI-Begin c5Fm8 20260929 Claude Code
/**
 * AI 响应缓存按模型隔离的回归测试。
 *
 * <p>背景：缓存 key 原先只含请求内容，切换默认 Provider 后会命中旧模型的结果（TTL 内）。
 * 本测试固定「默认 Provider 参与 key」的契约。
 */
class AIResponseCacheServiceTest {

    private AIModelConfigService configService;

    @BeforeEach
    void setUp() {
        configService = mock(AIModelConfigService.class);
        when(configService.getDefaultProvider()).thenReturn("provider-a");
    }

    private AIResponseCacheService newService() {
        AIConfig aiConfig = mock(AIConfig.class);
        when(aiConfig.isCacheEnabled()).thenReturn(true);
        when(aiConfig.getCacheMaxSize()).thenReturn(100);
        when(aiConfig.getCacheTtlSeconds()).thenReturn(600);
        AIResponseCacheService service =
                new AIResponseCacheService(aiConfig, new ObjectMapper(), configService);
        service.initCache();
        return service;
    }

    @Test
    @DisplayName("同一请求在同一默认 Provider 下命中缓存")
    void sameProviderHitsCache() {
        AIResponseCacheService service = newService();
        service.put("sql-generation", "请求内容", "第一次结果");

        Optional<String> cached = service.get("sql-generation", "请求内容", String.class);

        assertTrue(cached.isPresent());
        assertEquals("第一次结果", cached.get());
    }

    @Test
    @DisplayName("切换默认 Provider 后不再命中旧模型的缓存")
    void switchingDefaultProviderMissesCache() {
        AIResponseCacheService service = newService();
        service.put("sql-generation", "请求内容", "旧模型结果");

        when(configService.getDefaultProvider()).thenReturn("provider-b");

        assertFalse(service.get("sql-generation", "请求内容", String.class).isPresent());
    }

    @Test
    @DisplayName("不同缓存类型互不干扰")
    void cacheTypeIsPartOfKey() {
        AIResponseCacheService service = newService();
        service.put("sql-generation", "请求内容", "生成结果");

        assertFalse(service.get("sql-optimization", "请求内容", String.class).isPresent());
    }
}
// @AI-End c5Fm8 20260929 Claude Code
