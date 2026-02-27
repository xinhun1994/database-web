package com.database.dto;

import lombok.Data;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.NotBlank;

@Data
public class RedisDeserializeRequest {
    @NotNull(message = "连接ID不能为空")
    private Long connectionId;
    
    @NotNull(message = "数据库索引不能为空")
    private Integer database;
    
    @NotBlank(message = "key名称不能为空")
    private String key;
    
    private String field; // Hash字段名（可选，如果是Hash类型）
    
    @NotBlank(message = "序列化类型不能为空")
    private String format; // javaserialize, phpserialize, msgpack, pickle
}
