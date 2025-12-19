package com.database.dto;

import lombok.Data;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotNull;

/**
 * 系统设置DTO
 */
@Data
public class SystemSettingsDTO {
    /**
     * SQL执行连接超时时间（毫秒）
     * 0表示永不超时
     */
    @NotNull(message = "SQL执行连接超时时间不能为空")
    @Min(value = 0, message = "连接超时时间不能小于0（0表示永不超时）")
    private Long sqlExecutionConnectionTimeout;
    
    /**
     * SQL查询连接超时时间（毫秒）
     * 0表示永不超时
     */
    @NotNull(message = "SQL查询连接超时时间不能为空")
    @Min(value = 0, message = "连接超时时间不能小于0（0表示永不超时）")
    private Long sqlQueryConnectionTimeout;
}

