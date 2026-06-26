package com.database.dto;

import lombok.Data;

import javax.validation.constraints.NotBlank;

@Data
public class AIModelTestRequestDTO {

    @NotBlank(message = "Provider 名称不能为空")
    private String provider;
}
