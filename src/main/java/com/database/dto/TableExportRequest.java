package com.database.dto;

import lombok.Data;
import javax.validation.Valid;
import javax.validation.constraints.NotEmpty;
import java.util.List;

/**
 * 表导出请求DTO
 */
@Data
public class TableExportRequest {
    /**
     * 要导出的表列表
     */
    @NotEmpty(message = "至少选择一个表")
    @Valid
    private List<TableInfo> tables;
    
    /**
     * 表信息
     */
    @Data
    public static class TableInfo {
        /**
         * Schema名称（可选）
         */
        private String schema;
        
        /**
         * 表名（必填）
         */
        @javax.validation.constraints.NotBlank(message = "表名不能为空")
        private String tableName;
    }
}

