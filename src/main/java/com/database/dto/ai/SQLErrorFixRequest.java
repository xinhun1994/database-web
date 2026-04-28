package com.database.dto.ai;

import lombok.Data;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;

/**
 * SQL错误分析与修复请求
 */
@Data
public class SQLErrorFixRequest {
    @NotNull(message = "连接ID不能为空")
    private Long connectionId;

    @NotBlank(message = "SQL语句不能为空")
    private String sql;

    @NotBlank(message = "错误信息不能为空")
    private String errorMessage;
}
