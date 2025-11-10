package com.database.service;

import java.util.List;
import java.util.Map;

public interface DatabaseObjectService {
    List<Map<String, Object>> getTables(Long connectionId, String schema);
    
    List<Map<String, Object>> getViews(Long connectionId, String schema);
    
    List<Map<String, Object>> getIndexes(Long connectionId, String schema, String tableName);
    
    List<Map<String, Object>> getSynonyms(Long connectionId, String schema);
    
    List<Map<String, Object>> getProcedures(Long connectionId, String schema);
    
    List<Map<String, Object>> getTriggers(Long connectionId, String schema, String tableName);
    
    Map<String, Object> getTableStructure(Long connectionId, String schema, String tableName);
    
    String generateDdl(Long connectionId, String schema, String objectType, String objectName);
    
    List<String> getSchemas(Long connectionId);
}

