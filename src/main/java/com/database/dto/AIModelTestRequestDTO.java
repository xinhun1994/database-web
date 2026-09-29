package com.database.dto;

import com.database.enums.AIModelProviderType;
import lombok.Data;

import javax.validation.constraints.NotBlank;

@Data
public class AIModelTestRequestDTO {

    @NotBlank(message = "Provider 名称不能为空")
    private String provider;

    // @AI-Begin z6Jy5 20260929 Claude Code
    /**
     * 以下为可选字段，用于支持「未保存先测试」：
     * 条目尚未落库时，前端把表单里填好的连接参数内联传下来。
     */
    private String apiKey;

    private String baseUrl;

    private String model;

    private AIModelProviderType type;
    // @AI-End z6Jy5 20260929 Claude Code
}
