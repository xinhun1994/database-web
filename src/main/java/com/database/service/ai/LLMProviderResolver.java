package com.database.service.ai;

import com.database.model.ai.AIModelProviderEntry;
import com.database.service.AIModelConfigService;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 运行期选择使用哪个 Provider。
 *
 * <p>对外签名保持不变（功能服务只依赖 {@link #getAvailableProvider()}），内部改为按「配置条目」
 * 而非「Spring Bean」解析，从而支持任意数量的 OpenAI 兼容端点。
 */
@Service
@RequiredArgsConstructor
public class LLMProviderResolver {

    private final AIModelConfigService aiModelConfigService;
    private final OpenAICompatibleProviderFactory providerFactory;

    /**
     * 取默认条目；默认条目不可用时按配置列表顺序取第一个可用条目。
     *
     * @return 无可用 Provider 时返回 null
     */
    public LLMProvider getAvailableProvider() {
        // @AI-Begin w5Gm4 20260929 Claude Code
        String defaultId = aiModelConfigService.getDefaultProvider();
        List<AIModelProviderEntry> entries = aiModelConfigService.listProviderEntries();
        for (AIModelProviderEntry entry : entries) {
            if (StringUtils.equalsIgnoreCase(entry.getId(), defaultId)) {
                LLMProvider provider = providerFactory.getOrCreate(entry);
                if (provider != null && provider.isAvailable()) {
                    return provider;
                }
            }
        }
        for (AIModelProviderEntry entry : entries) {
            LLMProvider provider = providerFactory.getOrCreate(entry);
            if (provider != null && provider.isAvailable()) {
                return provider;
            }
        }
        return null;
        // @AI-End w5Gm4 20260929 Claude Code
    }

    /**
     * 按条目 id 取 Provider。
     *
     * @return 条目不存在时返回 null
     */
    public LLMProvider getProvider(String providerId) {
        // @AI-Begin c2Pb6 20260929 Claude Code
        if (StringUtils.isBlank(providerId)) {
            return null;
        }
        return aiModelConfigService.listProviderEntries().stream()
                .filter(entry -> providerId.equalsIgnoreCase(entry.getId()))
                .findFirst()
                .map(providerFactory::getOrCreate)
                .orElse(null);
        // @AI-End c2Pb6 20260929 Claude Code
    }
}
