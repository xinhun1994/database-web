package com.database.dto;

import lombok.Data;
import javax.validation.constraints.NotBlank;
import java.util.List;

/**
 * 连接分组DTO
 */
@Data
public class ConnectionGroupDTO {
    private Long id;
    
    @NotBlank(message = "分组名称不能为空")
    private String name;
    
    private String description;
    
    /**
     * 分组包含的连接ID列表
     */
    private List<Long> connectionIds;
}

