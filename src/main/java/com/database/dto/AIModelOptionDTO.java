package com.database.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AIModelOptionDTO {

    private String id;

    /** 展示名称，缺省时使用 id */
    private String name;
}
