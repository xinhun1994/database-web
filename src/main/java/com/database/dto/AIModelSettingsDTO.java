package com.database.dto;

import lombok.Data;

import javax.validation.Valid;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import java.util.List;

/**
 * AI 大模型系统配置（存库 + 页面编辑）
 */
@Data
public class AIModelSettingsDTO {

    @NotNull(message = "AI总开关不能为空")
    private Boolean enabled;

    @NotBlank(message = "默认 Provider 不能为空")
    private String defaultProvider;

    // @AI-Begin b9Nw3 20260929 Claude Code
    /** Provider 条目列表，顺序即「默认项不可用时」的兜底优先级 */
    @Valid
    private List<AIModelProviderEntryDTO> providers;
    // @AI-End b9Nw3 20260929 Claude Code

    @Valid
    @NotNull(message = "AI功能开关不能为空")
    private AIFeatureFlagsDTO features;
}
