package com.database.dto;

import lombok.Data;

import javax.validation.constraints.NotBlank;

@Data
public class AIModelListModelsRequestDTO {

    @NotBlank(message = "Provider 名称不能为空")
    private String provider;

    /** 可选：使用表单中尚未保存的 API Key */
    private String apiKey;

    /** 可选：使用表单中尚未保存的 Base URL */
    private String baseUrl;
}
