package com.database.dto;

import lombok.Data;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Min;
import javax.validation.constraints.Max;

@Data
public class RedisKeyListRequest {
    @NotNull(message = "连接ID不能为空")
    private Long connectionId;
    
    @NotNull(message = "数据库索引不能为空")
    @Min(value = 0, message = "数据库索引必须在0-15之间")
    @Max(value = 15, message = "数据库索引必须在0-15之间")
    private Integer database;
    
    private String pattern; // 过滤模式（可选，支持通配符）
    
    @Min(value = 1, message = "页码必须大于0")
    private Integer page = 1;
    
    @Min(value = 1, message = "每页大小必须大于0")
    private Integer size = 20;
}

