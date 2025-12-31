package com.database.dto;

import lombok.Data;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.Min;
import javax.validation.constraints.Max;
import java.util.List;

@Data
public class RedisDeleteRequest {
    @NotNull(message = "连接ID不能为空")
    private Long connectionId;
    
    @NotNull(message = "数据库索引不能为空")
    @Min(value = 0, message = "数据库索引必须在0-15之间")
    @Max(value = 15, message = "数据库索引必须在0-15之间")
    private Integer database;
    
    @NotEmpty(message = "要删除的key列表不能为空")
    private List<String> keys;
}

