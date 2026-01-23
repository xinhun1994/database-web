package com.database.dto;

import lombok.Data;
import javax.validation.Valid;
import javax.validation.constraints.NotEmpty;
import java.util.List;
import java.util.Map;

/**
 * 更新表结构请求DTO
 */
@Data
public class UpdateTableStructureRequest {
    /**
     * 原始表名
     */
    private String originalTableName;
    
    /**
     * 新表名（如果为空则不修改表名）
     */
    private String newTableName;
    
    /**
     * 列信息列表
     */
    @NotEmpty(message = "列信息不能为空")
    @Valid
    private List<ColumnInfo> columns;
    
    /**
     * 主键列名列表
     */
    private List<String> primaryKeys;
    
    /**
     * 列信息
     */
    @Data
    public static class ColumnInfo {
        /**
         * 列名
         */
        private String columnName;
        
        /**
         * 数据类型（JDBC类型代码）
         */
        private Integer dataType;
        
        /**
         * 类型名称（如VARCHAR, NUMBER等）
         */
        private String typeName;
        
        /**
         * 列长度
         */
        private Integer columnSize;
        
        /**
         * 小数位数
         */
        private Integer decimalDigits;
        
        /**
         * 是否可空（1=可空，0=不可空）
         */
        private Integer nullable;
        
        /**
         * 默认值
         */
        private String columnDef;
        
        /**
         * 备注
         */
        private String remarks;
        
        /**
         * 是否为新列（前端标记）
         */
        private Boolean isNew;
        
        /**
         * 是否为已删除的列（前端标记）
         */
        private Boolean isDeleted;
        
        /**
         * 原始列名（用于重命名列）
         */
        private String originalColumnName;
    }
}
