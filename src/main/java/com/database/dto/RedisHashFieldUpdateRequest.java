package com.database.dto;

import lombok.Data;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.NotBlank;

@Data
public class RedisHashFieldUpdateRequest {
    @NotNull(message = "连接ID不能为空")
    private Long connectionId;
    
    @NotNull(message = "数据库索引不能为空")
    private Integer database;
    
    @NotBlank(message = "key名称不能为空")
    private String key;
    
    @NotBlank(message = "字段名不能为空")
    private String field;
    
    @NotBlank(message = "字段值不能为空")
    private String value;
}
