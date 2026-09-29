package com.database.model.ai;

import com.database.enums.AIModelProviderType;
import lombok.Data;

/**
 * Provider 配置条目的运行期视图：一个条目对应一个 OpenAI 协议端点。
 *
 * <p>与 {@code StoredProviderConfig}（持久化形态）的区别在于：这里的配置已合并完 yml 默认值，
 * 且方言已解析为枚举，可以直接交给 Provider 使用。
 */
// @AI-Begin m4Xp9 20260929 Claude Code
@Data
public class AIModelProviderEntry {

    private String id;

    private String name;

    private AIModelProviderType type = AIModelProviderType.GENERIC;

    private AIModelProviderRuntimeConfig config = new AIModelProviderRuntimeConfig();
}
// @AI-End m4Xp9 20260929 Claude Code
