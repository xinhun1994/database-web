package com.database.service.ai;

import java.util.List;
import java.util.Map;

/**
 * Schema服务接口
 */
public interface SchemaService {
    /**
     * 获取数据库Schema
     */
    Map<String, Object> getSchema(Long connectionId);
    
    /**
     * 获取表列表
     */
    List<Map<String, Object>> getTables(Long connectionId);
    
    /**
     * 获取表结构
     */
    Map<String, Object> getTableStructure(Long connectionId, String tableName);
    
    /**
     * 获取Schema的Prompt文本
     */
    String getSchemaPrompt(Long connectionId);
}

