package com.database.dto;

import lombok.Data;

import javax.validation.Valid;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;

/**
 * AI 大模型系统配置（存库 + 页面编辑）
 */
@Data
public class AIModelSettingsDTO {

    @NotNull(message = "AI总开关不能为空")
    private Boolean enabled;

    @NotBlank(message = "默认 Provider 不能为空")
    private String defaultProvider;

    @Valid
    @NotNull(message = "DeepSeek 配置不能为空")
    private AIModelProviderConfigDTO deepseek;

    @Valid
    @NotNull(message = "豆包配置不能为空")
    private AIModelProviderConfigDTO doubao;

    @Valid
    @NotNull(message = "AI功能开关不能为空")
    private AIFeatureFlagsDTO features;
}
