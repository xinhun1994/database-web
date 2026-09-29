package com.database.service.ai;

import com.database.enums.AIModelProviderType;
import com.database.model.ai.AIModelProviderEntry;
import com.database.model.ai.AIModelProviderRuntimeConfig;
import com.database.service.ai.impl.OpenAICompatibleProvider;
import com.database.service.impl.AIModelConfigServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 按配置条目创建 / 复用 {@link OpenAICompatibleProvider}。
 *
 * <p>刻意不依赖 {@code AIModelConfigService}：条目以参数传入，因此不存在
 * 「Provider → 配置服务 → Provider 列表 → Provider」的循环依赖，也就不再需要 {@code @Lazy}。
 */
// @AI-Begin h8Ls1 20260929 Claude Code
@Service
@RequiredArgsConstructor
@Slf4j
public class OpenAICompatibleProviderFactory {

    private final ObjectMapper objectMapper;

    private final Map<String, OpenAICompatibleProvider> cache = new ConcurrentHashMap<>();

    /** 按条目 id 复用实例；配置变更事件会清空缓存，保证拿到的是最新配置 */
    public LLMProvider getOrCreate(AIModelProviderEntry entry) {
        if (entry == null || StringUtils.isBlank(entry.getId())) {
            return null;
        }
        return cache.computeIfAbsent(entry.getId(), key -> new OpenAICompatibleProvider(
                entry.getId(), entry.getName(), entry.getType(), entry.getConfig(), objectMapper));
    }

    /** 为「尚未保存」的条目临时创建实例（用于保存前的连通性测试），不进缓存 */
    public LLMProvider createAdHoc(String id, String name, AIModelProviderType type,
                                   AIModelProviderRuntimeConfig runtime) {
        return new OpenAICompatibleProvider(id, name, type, runtime, objectMapper);
    }

    @EventListener
    public void onConfigChanged(AIModelConfigServiceImpl.AIModelConfigChangedEvent event) {
        cache.clear();
    }
}
// @AI-End h8Ls1 20260929 Claude Code
