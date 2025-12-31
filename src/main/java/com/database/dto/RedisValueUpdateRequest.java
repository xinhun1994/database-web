package com.database.dto;

import lombok.Data;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Min;
import javax.validation.constraints.Max;

@Data
public class RedisValueUpdateRequest {
    @NotNull(message = "连接ID不能为空")
    private Long connectionId;
    
    @NotNull(message = "数据库索引不能为空")
    @Min(value = 0, message = "数据库索引必须在0-15之间")
    @Max(value = 15, message = "数据库索引必须在0-15之间")
    private Integer database;
    
    @NotBlank(message = "key名称不能为空")
    private String key;
    
    @NotBlank(message = "key类型不能为空")
    private String type; // string, list, set, hash, zset
    
    @NotNull(message = "值不能为空")
    private Object value; // 新值
    
    private Long ttl; // 过期时间（可选，秒）
}

