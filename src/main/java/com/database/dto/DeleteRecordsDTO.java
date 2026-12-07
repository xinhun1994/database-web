package com.database.dto;

import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.NotNull;
import java.util.List;

// @AI-Begin D8sQ3 20261204 Claude Code
/**
 * 按 ROWID 删除查询结果行的请求参数。
 */
@Data
public class DeleteRecordsDTO {
    @NotNull(message = "连接ID不能为空")
    private Long connectionId;

    @NotBlank(message = "表名不能为空")
    private String tableName;

    @NotEmpty(message = "待删除的 ROWID 不能为空")
    private List<String> rowids;

    /** 查询页签会话 id：携带后并入库该页签的事务上下文 */
    private String sessionId;
}
// @AI-End D8sQ3 20261204 Claude Code
