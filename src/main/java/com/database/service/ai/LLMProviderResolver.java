package com.database.service.ai;

import com.database.service.AIModelConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class LLMProviderResolver {

    private final AIModelConfigService aiModelConfigService;
    private final List<LLMProvider> llmProviders;

    public LLMProvider getAvailableProvider() {
        String providerName = aiModelConfigService.getDefaultProvider();
        LLMProvider primary = llmProviders.stream()
                .filter(provider -> provider.getName().equalsIgnoreCase(providerName))
                .filter(LLMProvider::isAvailable)
                .findFirst()
                .orElse(null);
        if (primary != null) {
            return primary;
        }
        return llmProviders.stream()
                .filter(LLMProvider::isAvailable)
                .findFirst()
                .orElse(null);
    }

    public LLMProvider getProvider(String providerName) {
        return llmProviders.stream()
                .filter(provider -> provider.getName().equalsIgnoreCase(providerName))
                .findFirst()
                .orElse(null);
    }
}
