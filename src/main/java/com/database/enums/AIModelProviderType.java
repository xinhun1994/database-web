package com.database.enums;

// @AI-Begin w6Jp3 20260929 Claude Code
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
// @AI-End w6Jp3 20260929 Claude Code
import org.apache.commons.lang3.StringUtils;

/**
 * AI 模型 Provider 的协议方言。
 *
 * <p>所有方言都走 OpenAI 兼容的 {@code /chat/completions} 协议，差异仅在于个别厂商的特有字段
 * （例如豆包的 {@code enable_thinking}）。把方言作为「配置条目的一个属性」而非「一个 Provider 类」，
 * 才能让任意数量的 OpenAI 兼容端点共存。
 */
// @AI-Begin e7Kq2 20260929 Claude Code
public enum AIModelProviderType {

    /** 通用 OpenAI 兼容端点（vLLM / Ollama / OneAPI / 自建网关等） */
    GENERIC("generic", "通用(OpenAI 兼容)"),

    /** DeepSeek 官方 API */
    DEEPSEEK("deepseek", "DeepSeek"),

    /** 火山方舟豆包 */
    DOUBAO("doubao", "豆包 (Doubao)");

    private final String code;
    private final String displayName;

    AIModelProviderType(String code, String displayName) {
        this.code = code;
        this.displayName = displayName;
    }

    // @AI-Begin h2Qz8 20260929 Claude Code
    /**
     * 序列化时输出 code（如 {@code "doubao"}）而非枚举名（{@code "DOUBAO"}）。
     *
     * <p>前端与存储层都以 code 为准，若按枚举名输出，前端下拉框匹配不到选项、回显成原始值。
     */
    @JsonValue
    // @AI-End h2Qz8 20260929 Claude Code
    public String getCode() {
        return code;
    }

    public String getDisplayName() {
        return displayName;
    }

    /**
     * 按 code 解析方言，未知或空值一律回落 {@link #GENERIC}。
     *
     * <p>此处刻意不抛异常：方言值来自用户可编辑的配置，一个拼错的方言不应导致整份配置加载失败。
     */
    // @AI-Begin h2Qz8 20260929 Claude Code
    @JsonCreator
    // @AI-End h2Qz8 20260929 Claude Code
    public static AIModelProviderType fromCode(String code) {
        if (StringUtils.isBlank(code)) {
            return GENERIC;
        }
        String normalized = code.trim();
        for (AIModelProviderType type : values()) {
            if (type.code.equalsIgnoreCase(normalized)) {
                return type;
            }
        }
        return GENERIC;
    }
}
// @AI-End e7Kq2 20260929 Claude Code
