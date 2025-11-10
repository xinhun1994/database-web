package com.database.dto;

import lombok.Data;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import java.util.Map;

@Data
public class UpdateDTO {
    @NotNull(message = "连接ID不能为空")
    private Long connectionId;
    
    @NotBlank(message = "表名不能为空")
    private String tableName;
    
    @NotNull(message = "更新数据不能为空")
    private Map<String, Object> data;
    
    @NotNull(message = "条件不能为空")
    private Map<String, Object> where;
}

