package com.database.service.ai.impl;

import com.database.exception.AiServiceException;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.DatabaseObjectService;
import com.database.service.ai.SchemaService;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.annotation.PostConstruct;
import java.time.Duration;
import java.util.*;
import java.util.Objects;

/**
 * Schema服务实现
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SchemaServiceImpl implements SchemaService {
    
    private final ConnectionConfigRepository connectionRepository;
    private final DatabaseObjectService databaseObjectService;
    
    @Value("${ai.schema-cache.enabled:true}")
    private boolean schemaCacheEnabled;
    
    @Value("${ai.schema-cache.max-size:100}")
    private long schemaCacheMaxSize;
    
    @Value("${ai.schema-cache.ttl-seconds:300}")
    private long schemaCacheTtlSeconds;
    
    @Value("${ai.schema-prompt.max-tables:20}")
    private int maxTables;
    
    @Value("${ai.schema-prompt.max-columns-per-table:30}")
    private int maxColumnsPerTable;
    
    @Value("${ai.schema-prompt.max-length:8000}")
    private int maxPromptLength;
    
    private Cache<Long, List<Map<String, Object>>> tablesCache;
    private Cache<String, Map<String, Object>> structureCache;
    private Cache<Long, String> schemaPromptCache;
    
    @PostConstruct
    void initCaches() {
        if (!schemaCacheEnabled) {
            log.info("Schema缓存已关闭");
            return;
        }
        Duration ttl = Duration.ofSeconds(Math.max(schemaCacheTtlSeconds, 60));
        tablesCache = Caffeine.newBuilder()
                .maximumSize(Math.max(schemaCacheMaxSize, 10))
                .expireAfterWrite(ttl)
                .build();
        structureCache = Caffeine.newBuilder()
                .maximumSize(Math.max(schemaCacheMaxSize * 5, 50))
                .expireAfterWrite(ttl)
                .build();
        schemaPromptCache = Caffeine.newBuilder()
                .maximumSize(Math.max(schemaCacheMaxSize, 10))
                .expireAfterWrite(ttl)
                .build();
        log.info("Schema缓存已初始化: enabled={}, maxSize={}, ttlSeconds={}",
                schemaCacheEnabled, schemaCacheMaxSize, schemaCacheTtlSeconds);
    }
    
    @Override
    public Map<String, Object> getSchema(Long connectionId) {
        Objects.requireNonNull(connectionId, "connectionId不能为空");
        ConnectionConfig config = getConnection(connectionId);
        
        Map<String, Object> schema = new HashMap<>();
        schema.put("connectionId", connectionId);
        schema.put("connectionName", config.getName());
        schema.put("databaseType", config.getDatabaseType());
        schema.put("database", config.getDatabase());
        schema.put("schema", config.getSchema());
        
        // 获取表列表
        List<Map<String, Object>> tables = getTables(connectionId);
        schema.put("tables", tables);
        
        return schema;
    }
    
    @Override
    public List<Map<String, Object>> getTables(Long connectionId) {
        Objects.requireNonNull(connectionId, "connectionId不能为空");
        if (!schemaCacheEnabled || tablesCache == null) {
            return fetchTables(connectionId);
        }
        return tablesCache.get(connectionId, this::fetchTables);
    }
    
    @Override
    public Map<String, Object> getTableStructure(Long connectionId, String tableName) {
        Objects.requireNonNull(connectionId, "connectionId不能为空");
        if (!schemaCacheEnabled || structureCache == null) {
            return fetchTableStructure(connectionId, tableName);
        }
        String cacheKey = buildStructureCacheKey(connectionId, tableName);
        return structureCache.get(cacheKey, key -> fetchTableStructure(connectionId, tableName));
    }
    
    @Override
    public String getSchemaPrompt(Long connectionId) {
        Objects.requireNonNull(connectionId, "connectionId不能为空");
        if (!schemaCacheEnabled || schemaPromptCache == null) {
            return buildSchemaPrompt(connectionId);
        }
        return schemaPromptCache.get(connectionId, this::buildSchemaPrompt);
    }
    
    private ConnectionConfig getConnection(Long connectionId) {
        Objects.requireNonNull(connectionId, "connectionId不能为空");
        return connectionRepository.findById(connectionId)
                .orElseThrow(() -> AiServiceException.notFound("连接配置不存在"));
    }
    
    private List<Map<String, Object>> fetchTables(Long connectionId) {
        ConnectionConfig config = getConnection(connectionId);
        String schema = config.getSchema();
        List<Map<String, Object>> tables = databaseObjectService.getTables(connectionId, schema);
        return tables != null ? tables : Collections.emptyList();
    }
    
    private Map<String, Object> fetchTableStructure(Long connectionId, String tableName) {
        ConnectionConfig config = getConnection(connectionId);
        String schema = config.getSchema();
        Map<String, Object> structure = databaseObjectService.getTableStructure(connectionId, schema, tableName);
        return structure != null ? structure : Collections.emptyMap();
    }
    
    private String buildStructureCacheKey(Long connectionId, String tableName) {
        return connectionId + "::" + tableName.toLowerCase(Locale.ROOT);
    }
    
    private String buildSchemaPrompt(Long connectionId) {
        try {
            ConnectionConfig config = getConnection(connectionId);
            
            StringBuilder prompt = new StringBuilder();
            prompt.append("数据库连接信息：\n");
            prompt.append("- 连接名称：").append(config.getName()).append("\n");
            prompt.append("- 数据库类型：").append(config.getDatabaseType()).append("\n");
            prompt.append("- 数据库名：").append(config.getDatabase()).append("\n");
            if (config.getSchema() != null && !config.getSchema().isEmpty()) {
                prompt.append("- Schema：").append(config.getSchema()).append("\n");
            }
            prompt.append("\n");
            
            List<Map<String, Object>> tables = getTables(connectionId);
            if (tables != null && !tables.isEmpty()) {
                // 限制表数量
                int tableCount = Math.min(tables.size(), maxTables);
                boolean hasMoreTables = tables.size() > maxTables;
                
                prompt.append("数据库表列表");
                if (hasMoreTables) {
                    prompt.append("（显示前").append(tableCount).append("个，共").append(tables.size()).append("个表）");
                }
                prompt.append("：\n");
                
                for (int i = 0; i < tableCount; i++) {
                    Map<String, Object> table = tables.get(i);
                    String tableName = (String) table.get("tableName");
                    String remarks = (String) table.get("remarks");
                    
                    // 检查当前长度，如果接近限制，只显示表名
                    int currentLength = prompt.length();
                    if (currentLength > maxPromptLength * 0.8) {
                        // 如果已经超过80%的限制，后续只显示表名
                        prompt.append("- ").append(tableName);
                        if (remarks != null && !remarks.isEmpty()) {
                            prompt.append(" (").append(remarks).append(")");
                        }
                        prompt.append("\n");
                        continue;
                    }
                    
                    prompt.append("- ").append(tableName);
                    if (remarks != null && !remarks.isEmpty()) {
                        prompt.append(" (").append(remarks).append(")");
                    }
                    prompt.append("\n");
                    
                    Map<String, Object> structure = getTableStructure(connectionId, tableName);
                    if (structure != null && !structure.isEmpty()) {
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> columns = (List<Map<String, Object>>) structure.get("columns");
                        if (columns != null && !columns.isEmpty()) {
                            // 限制字段数量
                            int columnCount = Math.min(columns.size(), maxColumnsPerTable);
                            boolean hasMoreColumns = columns.size() > maxColumnsPerTable;
                            
                            prompt.append("  字段");
                            if (hasMoreColumns) {
                                prompt.append("（显示前").append(columnCount).append("个，共").append(columns.size()).append("个字段）");
                            }
                            prompt.append("：\n");
                            
                            for (int j = 0; j < columnCount; j++) {
                                Map<String, Object> column = columns.get(j);
                                prompt.append("    - ").append(column.get("columnName"))
                                       .append(" (").append(column.get("typeName")).append(")");
                                if (column.get("remarks") != null) {
                                    String columnRemarks = column.get("remarks").toString();
                                    // 限制备注长度
                                    if (columnRemarks.length() > 50) {
                                        columnRemarks = columnRemarks.substring(0, 50) + "...";
                                    }
                                    prompt.append(" - ").append(columnRemarks);
                                }
                                prompt.append("\n");
                                
                                // 检查长度，如果超过限制则停止
                                if (prompt.length() > maxPromptLength) {
                                    prompt.append("    ...（字段信息已截断）\n");
                                    break;
                                }
                            }
                            
                            if (hasMoreColumns) {
                                prompt.append("    ...（还有").append(columns.size() - columnCount).append("个字段）\n");
                            }
                        }
                        
                        @SuppressWarnings("unchecked")
                        List<String> primaryKeys = (List<String>) structure.get("primaryKeys");
                        if (primaryKeys != null && !primaryKeys.isEmpty()) {
                            prompt.append("  主键：").append(String.join(", ", primaryKeys)).append("\n");
                        }
                    }
                    prompt.append("\n");
                    
                    // 检查总长度，如果超过限制则停止
                    if (prompt.length() > maxPromptLength) {
                        prompt.append("...（表信息已截断，共").append(tables.size()).append("个表）\n");
                        break;
                    }
                }
                
                if (hasMoreTables) {
                    prompt.append("...（还有").append(tables.size() - tableCount).append("个表未显示）\n");
                }
            } else {
                prompt.append("数据库中没有表。\n");
            }
            
            // 最终截断，确保不超过最大长度
            String result = prompt.toString();
            if (result.length() > maxPromptLength) {
                result = result.substring(0, maxPromptLength) + "\n...（Schema信息已截断）";
                log.warn("Schema Prompt超过最大长度限制，已截断: connectionId={}, length={}", 
                    connectionId, prompt.length());
            }
            
            return result;
        } catch (Exception e) {
            log.error("生成Schema Prompt失败", e);
            return "无法获取数据库Schema信息：" + e.getMessage();
        }
    }
}

