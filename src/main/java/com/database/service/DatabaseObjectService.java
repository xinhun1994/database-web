package com.database.service;

import java.io.OutputStream;
import java.util.List;
import java.util.Map;

public interface DatabaseObjectService {
    List<Map<String, Object>> getTables(Long connectionId, String schema);
    
    List<Map<String, Object>> getViews(Long connectionId, String schema);
    
    List<Map<String, Object>> getIndexes(Long connectionId, String schema, String tableName);
    
    List<Map<String, Object>> getSynonyms(Long connectionId, String schema);
    
    List<Map<String, Object>> getProcedures(Long connectionId, String schema);
    
    List<Map<String, Object>> getTriggers(Long connectionId, String schema, String tableName);
    
    List<Map<String, Object>> getSequences(Long connectionId, String schema);
    
    Map<String, Object> getTableStructure(Long connectionId, String schema, String tableName);
    
    String generateDdl(Long connectionId, String schema, String objectType, String objectName);
    
    List<String> getSchemas(Long connectionId);
    
    /**
     * 导出表结构到Excel（流式）
     * @param connectionId 连接ID
     * @param tables 要导出的表列表，每个元素包含schema和tableName
     * @param outputStream 输出流
     * @param progressCallback 进度回调，参数为(current, total, tableName)
     */
    void exportTablesToExcelStream(Long connectionId, List<TableExportInfo> tables, 
                                   OutputStream outputStream, ProgressCallback progressCallback);
    
    /**
     * 表导出信息
     */
    class TableExportInfo {
        private String schema;
        private String tableName;
        
        public TableExportInfo(String schema, String tableName) {
            this.schema = schema;
            this.tableName = tableName;
        }
        
        public String getSchema() {
            return schema;
        }
        
        public String getTableName() {
            return tableName;
        }
    }
    
    /**
     * 进度回调接口
     */
    @FunctionalInterface
    interface ProgressCallback {
        void onProgress(int current, int total, String tableName);
    }
    
    /**
     * 更新表结构
     * @param connectionId 连接ID
     * @param schema Schema名称
     * @param request 更新请求
     */
    void updateTableStructure(Long connectionId, String schema, com.database.dto.UpdateTableStructureRequest request);
}

