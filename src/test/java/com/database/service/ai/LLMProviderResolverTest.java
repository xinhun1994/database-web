package com.database.service.ai;

import com.database.enums.AIModelProviderType;
import com.database.model.ai.AIModelProviderEntry;
import com.database.service.AIModelConfigService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// @AI-Begin b9Qx4 20260929 Claude Code
/**
 * Provider 解析顺序测试：默认条目优先，其次按配置列表顺序兜底。
 *
 * <p>顺序从「Spring bean 顺序」变为「配置列表顺序」，语义更确定 —— 本测试固定该契约。
 */
class LLMProviderResolverTest {

    private AIModelConfigService configService;
    private OpenAICompatibleProviderFactory factory;

    private AIModelProviderEntry entry(String id) {
        AIModelProviderEntry entry = new AIModelProviderEntry();
        entry.setId(id);
        entry.setName(id);
        entry.setType(AIModelProviderType.GENERIC);
        return entry;
    }

    private LLMProvider provider(boolean available) {
        LLMProvider provider = mock(LLMProvider.class);
        when(provider.isAvailable()).thenReturn(available);
        when(provider.getName()).thenReturn("provider");
        return provider;
    }

    private LLMProviderResolver newResolver(List<AIModelProviderEntry> entries, String defaultId,
                                            LLMProvider... providersByOrder) {
        configService = mock(AIModelConfigService.class);
        when(configService.listProviderEntries()).thenReturn(entries);
        when(configService.getDefaultProvider()).thenReturn(defaultId);
        factory = mock(OpenAICompatibleProviderFactory.class);
        for (int i = 0; i < entries.size(); i++) {
            when(factory.getOrCreate(entries.get(i))).thenReturn(providersByOrder[i]);
        }
        return new LLMProviderResolver(configService, factory);
    }

    @Test
    @DisplayName("默认条目可用时优先返回默认条目")
    void defaultEntryWinsWhenAvailable() {
        List<AIModelProviderEntry> entries = Arrays.asList(entry("a"), entry("b"));
        LLMProvider first = provider(true);
        LLMProvider second = provider(true);

        LLMProviderResolver resolver = newResolver(entries, "b", first, second);

        assertEquals(second, resolver.getAvailableProvider());
    }

    @Test
    @DisplayName("默认条目不可用时按配置列表顺序取第一个可用条目")
    void fallsBackToFirstAvailableInConfiguredOrder() {
        List<AIModelProviderEntry> entries = Arrays.asList(entry("a"), entry("b"), entry("c"));
        LLMProvider unavailable = provider(false);
        LLMProvider available = provider(true);
        LLMProvider alsoAvailable = provider(true);

        LLMProviderResolver resolver = newResolver(entries, "a", unavailable, available, alsoAvailable);

        assertEquals(available, resolver.getAvailableProvider());
    }

    @Test
    @DisplayName("默认条目不在列表中时同样按列表顺序兜底")
    void unknownDefaultIdStillResolvesByOrder() {
        List<AIModelProviderEntry> entries = Arrays.asList(entry("a"));
        LLMProvider available = provider(true);

        LLMProviderResolver resolver = newResolver(entries, "gone", available);

        assertEquals(available, resolver.getAvailableProvider());
    }

    @Test
    @DisplayName("全部条目不可用时返回 null")
    void returnsNullWhenNothingAvailable() {
        List<AIModelProviderEntry> entries = Arrays.asList(entry("a"), entry("b"));

        LLMProviderResolver resolver = newResolver(entries, "a", provider(false), provider(false));

        assertNull(resolver.getAvailableProvider());
    }

    @Test
    @DisplayName("没有任何条目时返回 null")
    void returnsNullWhenNoEntries() {
        LLMProviderResolver resolver = newResolver(Collections.emptyList(), "a");

        assertNull(resolver.getAvailableProvider());
    }

    @Test
    @DisplayName("按 id 取 Provider，未知 id 或空 id 返回 null")
    void getProviderById() {
        List<AIModelProviderEntry> entries = Collections.singletonList(entry("a"));
        LLMProvider expected = provider(true);

        LLMProviderResolver resolver = newResolver(entries, "a", expected);

        assertEquals(expected, resolver.getProvider("a"));
        assertNull(resolver.getProvider("nope"));
        assertNull(resolver.getProvider("  "));
        assertNull(resolver.getProvider(null));
    }
}
// @AI-End b9Qx4 20260929 Claude Code
