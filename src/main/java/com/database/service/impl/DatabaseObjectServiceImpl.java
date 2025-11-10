package com.database.service.impl;

import com.database.enums.DatabaseType;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.DatabaseObjectService;
import com.database.util.ConnectionManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.sql.*;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class DatabaseObjectServiceImpl implements DatabaseObjectService {
    
    private final ConnectionConfigRepository repository;
    private final ConnectionManager connectionManager;
    
    @Override
    public List<Map<String, Object>> getTables(Long connectionId, String schema) {
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        
        try {
            Connection conn = connectionManager.getConnection(connectionId, 
                convertToDTO(config), dbType);
            DatabaseMetaData metaData = conn.getMetaData();
            
            String catalog = null;
            String schemaPattern = schema != null ? schema : config.getSchema();
            String tableNamePattern = "%";
            String[] types = {"TABLE"};
            
            List<Map<String, Object>> tables = new ArrayList<>();
            try (ResultSet rs = metaData.getTables(catalog, schemaPattern, tableNamePattern, types)) {
                while (rs.next()) {
                    Map<String, Object> table = new HashMap<>();
                    table.put("tableName", rs.getString("TABLE_NAME"));
                    table.put("tableType", rs.getString("TABLE_TYPE"));
                    table.put("schema", rs.getString("TABLE_SCHEM"));
                    table.put("remarks", rs.getString("REMARKS"));
                    tables.add(table);
                }
            }
            return tables;
        } catch (SQLException e) {
            log.error("获取表列表失败", e);
            throw new RuntimeException("获取表列表失败: " + e.getMessage());
        }
    }
    
    @Override
    public List<Map<String, Object>> getViews(Long connectionId, String schema) {
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        
        try {
            Connection conn = connectionManager.getConnection(connectionId, 
                convertToDTO(config), dbType);
            DatabaseMetaData metaData = conn.getMetaData();
            
            String catalog = null;
            String schemaPattern = schema != null ? schema : config.getSchema();
            String viewNamePattern = "%";
            String[] types = {"VIEW"};
            
            List<Map<String, Object>> views = new ArrayList<>();
            try (ResultSet rs = metaData.getTables(catalog, schemaPattern, viewNamePattern, types)) {
                while (rs.next()) {
                    Map<String, Object> view = new HashMap<>();
                    view.put("viewName", rs.getString("TABLE_NAME"));
                    view.put("schema", rs.getString("TABLE_SCHEM"));
                    view.put("remarks", rs.getString("REMARKS"));
                    views.add(view);
                }
            }
            return views;
        } catch (SQLException e) {
            log.error("获取视图列表失败", e);
            throw new RuntimeException("获取视图列表失败: " + e.getMessage());
        }
    }
    
    @Override
    public List<Map<String, Object>> getIndexes(Long connectionId, String schema, String tableName) {
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        
        try {
            Connection conn = connectionManager.getConnection(connectionId, 
                convertToDTO(config), dbType);
            DatabaseMetaData metaData = conn.getMetaData();
            
            String catalog = null;
            String schemaPattern = schema != null ? schema : config.getSchema();
            
            List<Map<String, Object>> indexes = new ArrayList<>();
            try (ResultSet rs = metaData.getIndexInfo(catalog, schemaPattern, tableName, false, true)) {
                while (rs.next()) {
                    Map<String, Object> index = new HashMap<>();
                    index.put("indexName", rs.getString("INDEX_NAME"));
                    index.put("tableName", rs.getString("TABLE_NAME"));
                    index.put("columnName", rs.getString("COLUMN_NAME"));
                    index.put("nonUnique", rs.getBoolean("NON_UNIQUE"));
                    index.put("type", rs.getShort("TYPE"));
                    indexes.add(index);
                }
            }
            return indexes;
        } catch (SQLException e) {
            log.error("获取索引列表失败", e);
            throw new RuntimeException("获取索引列表失败: " + e.getMessage());
        }
    }
    
    @Override
    public List<Map<String, Object>> getSynonyms(Long connectionId, String schema) {
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        
        // Oracle和达梦支持同义词
        if (dbType != DatabaseType.ORACLE && dbType != DatabaseType.DM) {
            return Collections.emptyList();
        }
        
        try {
            Connection conn = connectionManager.getConnection(connectionId, 
                convertToDTO(config), dbType);
            
            String sql;
            if (dbType == DatabaseType.ORACLE) {
                sql = "SELECT SYNONYM_NAME, TABLE_OWNER, TABLE_NAME FROM ALL_SYNONYMS WHERE OWNER = ?";
            } else {
                sql = "SELECT SYNONYM_NAME, TABLE_OWNER, TABLE_NAME FROM DBA_SYNONYMS WHERE OWNER = ?";
            }
            
            List<Map<String, Object>> synonyms = new ArrayList<>();
            String schemaPattern = schema != null ? schema : config.getSchema();
            
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, schemaPattern);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        Map<String, Object> synonym = new HashMap<>();
                        synonym.put("synonymName", rs.getString("SYNONYM_NAME"));
                        synonym.put("tableOwner", rs.getString("TABLE_OWNER"));
                        synonym.put("tableName", rs.getString("TABLE_NAME"));
                        synonyms.add(synonym);
                    }
                }
            }
            return synonyms;
        } catch (SQLException e) {
            log.error("获取同义词列表失败", e);
            throw new RuntimeException("获取同义词列表失败: " + e.getMessage());
        }
    }
    
    @Override
    public List<Map<String, Object>> getProcedures(Long connectionId, String schema) {
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        
        try {
            Connection conn = connectionManager.getConnection(connectionId, 
                convertToDTO(config), dbType);
            DatabaseMetaData metaData = conn.getMetaData();
            
            String catalog = null;
            String schemaPattern = schema != null ? schema : config.getSchema();
            String procedureNamePattern = "%";
            
            List<Map<String, Object>> procedures = new ArrayList<>();
            try (ResultSet rs = metaData.getProcedures(catalog, schemaPattern, procedureNamePattern)) {
                while (rs.next()) {
                    Map<String, Object> procedure = new HashMap<>();
                    procedure.put("procedureName", rs.getString("PROCEDURE_NAME"));
                    procedure.put("procedureType", rs.getShort("PROCEDURE_TYPE"));
                    procedure.put("schema", rs.getString("PROCEDURE_SCHEM"));
                    procedures.add(procedure);
                }
            }
            return procedures;
        } catch (SQLException e) {
            log.error("获取存储过程列表失败", e);
            throw new RuntimeException("获取存储过程列表失败: " + e.getMessage());
        }
    }
    
    @Override
    public List<Map<String, Object>> getTriggers(Long connectionId, String schema, String tableName) {
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        
        try {
            Connection conn = connectionManager.getConnection(connectionId, 
                convertToDTO(config), dbType);
            
            String sql;
            String schemaPattern = schema != null ? schema : config.getSchema();
            
            if (dbType == DatabaseType.ORACLE) {
                sql = "SELECT TRIGGER_NAME, TRIGGER_TYPE, TRIGGERING_EVENT, STATUS FROM ALL_TRIGGERS WHERE OWNER = ?";
                if (tableName != null) {
                    sql += " AND TABLE_NAME = ?";
                }
            } else if (dbType == DatabaseType.MYSQL) {
                sql = "SELECT TRIGGER_NAME, EVENT_MANIPULATION, EVENT_OBJECT_TABLE, ACTION_TIMING FROM INFORMATION_SCHEMA.TRIGGERS WHERE TRIGGER_SCHEMA = ?";
                if (tableName != null) {
                    sql += " AND EVENT_OBJECT_TABLE = ?";
                }
            } else if (dbType == DatabaseType.DM) {
                // 达梦数据库使用 ALL_TRIGGERS，列名可能略有不同
                sql = "SELECT TRIGGER_NAME, TABLE_NAME, TRIGGERING_EVENT, STATUS FROM ALL_TRIGGERS WHERE OWNER = ?";
                if (tableName != null) {
                    sql += " AND TABLE_NAME = ?";
                }
            } else {
                return Collections.emptyList();
            }
            
            List<Map<String, Object>> triggers = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, schemaPattern);
                if (tableName != null) {
                    ps.setString(2, tableName);
                }
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        Map<String, Object> trigger = new HashMap<>();
                        trigger.put("triggerName", rs.getString(1));
                        // 达梦数据库可能没有 TRIGGER_TYPE 列，使用触发事件作为类型
                        if (dbType == DatabaseType.DM) {
                            trigger.put("triggerType", "TRIGGER"); // 默认类型
                            trigger.put("tableName", rs.getString(2));
                            trigger.put("triggeringEvent", rs.getString(3));
                            trigger.put("status", rs.getString(4));
                        } else {
                            trigger.put("triggerType", rs.getString(2));
                            trigger.put("tableName", tableName != null ? tableName : rs.getString(3));
                            trigger.put("status", rs.getString(4));
                        }
                        triggers.add(trigger);
                    }
                }
            }
            return triggers;
        } catch (SQLException e) {
            log.error("获取触发器列表失败", e);
            throw new RuntimeException("获取触发器列表失败: " + e.getMessage());
        }
    }
    
    @Override
    public Map<String, Object> getTableStructure(Long connectionId, String schema, String tableName) {
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        
        try {
            Connection conn = connectionManager.getConnection(connectionId, 
                convertToDTO(config), dbType);
            DatabaseMetaData metaData = conn.getMetaData();
            
            String catalog = null;
            String schemaPattern = schema != null ? schema : config.getSchema();
            
            Map<String, Object> structure = new HashMap<>();
            List<Map<String, Object>> columns = new ArrayList<>();
            
            try (ResultSet rs = metaData.getColumns(catalog, schemaPattern, tableName, "%")) {
                while (rs.next()) {
                    Map<String, Object> column = new HashMap<>();
                    column.put("columnName", rs.getString("COLUMN_NAME"));
                    column.put("dataType", rs.getInt("DATA_TYPE"));
                    column.put("typeName", rs.getString("TYPE_NAME"));
                    column.put("columnSize", rs.getInt("COLUMN_SIZE"));
                    column.put("decimalDigits", rs.getInt("DECIMAL_DIGITS"));
                    column.put("nullable", rs.getInt("NULLABLE"));
                    column.put("remarks", rs.getString("REMARKS"));
                    column.put("columnDef", rs.getString("COLUMN_DEF"));
                    columns.add(column);
                }
            }
            
            structure.put("tableName", tableName);
            structure.put("columns", columns);
            
            // 获取主键
            List<String> primaryKeys = new ArrayList<>();
            try (ResultSet rs = metaData.getPrimaryKeys(catalog, schemaPattern, tableName)) {
                while (rs.next()) {
                    primaryKeys.add(rs.getString("COLUMN_NAME"));
                }
            }
            structure.put("primaryKeys", primaryKeys);
            
            return structure;
        } catch (SQLException e) {
            log.error("获取表结构失败", e);
            throw new RuntimeException("获取表结构失败: " + e.getMessage());
        }
    }
    
    @Override
    public String generateDdl(Long connectionId, String schema, String objectType, String objectName) {
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        String schemaPattern = schema != null ? schema : config.getSchema();
        
        try {
            Connection conn = connectionManager.getConnection(connectionId, 
                convertToDTO(config), dbType);
            
            switch (objectType.toLowerCase()) {
                case "table":
                    return generateTableDdl(connectionId, conn, dbType, schemaPattern, objectName);
                case "view":
                    return generateViewDdl(conn, dbType, schemaPattern, objectName);
                case "index":
                    return generateIndexDdl(conn, dbType, schemaPattern, objectName);
                case "procedure":
                    return generateProcedureDdl(conn, dbType, schemaPattern, objectName);
                case "trigger":
                    return generateTriggerDdl(conn, dbType, schemaPattern, objectName);
                case "synonym":
                    return generateSynonymDdl(conn, dbType, schemaPattern, objectName);
                default:
                    throw new RuntimeException("不支持的对象类型: " + objectType);
            }
        } catch (SQLException e) {
            log.error("生成DDL失败", e);
            throw new RuntimeException("生成DDL失败: " + e.getMessage());
        }
    }
    
    private String generateTableDdl(Long connectionId, Connection conn, DatabaseType dbType, String schema, String tableName) throws SQLException {
        StringBuilder ddl = new StringBuilder();
        
        // 获取表结构
        Map<String, Object> structure = getTableStructure(connectionId, schema, tableName);
        
        if (structure == null || structure.isEmpty()) {
            return "-- 表不存在或无法获取表结构";
        }
        
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> columns = (List<Map<String, Object>>) structure.get("columns");
        @SuppressWarnings("unchecked")
        List<String> primaryKeys = (List<String>) structure.get("primaryKeys");
        
        // 生成CREATE TABLE语句
        ddl.append("CREATE TABLE ");
        if (schema != null && !schema.isEmpty()) {
            ddl.append(quoteIdentifier(dbType, schema)).append(".");
        }
        ddl.append(quoteIdentifier(dbType, tableName)).append(" (\n");
        
        // 生成列定义
        for (int i = 0; i < columns.size(); i++) {
            Map<String, Object> column = columns.get(i);
            if (i > 0) ddl.append(",\n");
            
            ddl.append("  ").append(quoteIdentifier(dbType, (String) column.get("columnName")))
               .append(" ").append(column.get("typeName"));
            
            Integer columnSize = (Integer) column.get("columnSize");
            Integer decimalDigits = (Integer) column.get("decimalDigits");
            if (columnSize != null && columnSize > 0) {
                ddl.append("(").append(columnSize);
                if (decimalDigits != null && decimalDigits > 0) {
                    ddl.append(",").append(decimalDigits);
                }
                ddl.append(")");
            }
            
            // 可空性
            Integer nullable = (Integer) column.get("nullable");
            if (nullable != null && nullable == 0) {
                ddl.append(" NOT NULL");
            }
            
            // 默认值
            String columnDef = (String) column.get("columnDef");
            if (columnDef != null && !columnDef.isEmpty()) {
                ddl.append(" DEFAULT ").append(columnDef);
            }
        }
        
        // 主键约束
        if (primaryKeys != null && !primaryKeys.isEmpty()) {
            ddl.append(",\n  PRIMARY KEY (");
            for (int i = 0; i < primaryKeys.size(); i++) {
                if (i > 0) ddl.append(", ");
                ddl.append(quoteIdentifier(dbType, primaryKeys.get(i)));
            }
            ddl.append(")");
        }
        
        ddl.append("\n)");
        
        // MySQL特定选项
        if (dbType == DatabaseType.MYSQL) {
            ddl.append(" ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        }
        
        ddl.append(";");
        
        return ddl.toString();
    }
    
    private String generateViewDdl(Connection conn, DatabaseType dbType, String schema, String viewName) throws SQLException {
        String sql;
        if (dbType == DatabaseType.ORACLE || dbType == DatabaseType.DM) {
            sql = "SELECT TEXT FROM ALL_VIEWS WHERE OWNER = ? AND VIEW_NAME = ?";
        } else if (dbType == DatabaseType.MYSQL) {
            sql = "SELECT VIEW_DEFINITION FROM INFORMATION_SCHEMA.VIEWS WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?";
        } else {
            return "-- 不支持的数据库类型";
        }
        
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, viewName);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String viewDefinition = rs.getString(1);
                    return String.format("CREATE OR REPLACE VIEW %s.%s AS\n%s;",
                        quoteIdentifier(dbType, schema),
                        quoteIdentifier(dbType, viewName),
                        viewDefinition);
                }
            }
        }
        return "-- 视图不存在或无法获取视图定义";
    }
    
    private String generateIndexDdl(Connection conn, DatabaseType dbType, String schema, String indexName) throws SQLException {
        DatabaseMetaData metaData = conn.getMetaData();
        StringBuilder ddl = new StringBuilder();
        
        // 获取索引信息
        List<String> columns = new ArrayList<>();
        boolean unique = true;
        String tableName = null;
        
        // 先尝试从所有表中查找索引
        try (ResultSet tables = metaData.getTables(null, schema, "%", new String[]{"TABLE"})) {
            while (tables.next()) {
                String currentTable = tables.getString("TABLE_NAME");
                try (ResultSet rs = metaData.getIndexInfo(null, schema, currentTable, false, true)) {
                    while (rs.next()) {
                        if (indexName.equals(rs.getString("INDEX_NAME"))) {
                            if (tableName == null) {
                                tableName = currentTable;
                                unique = !rs.getBoolean("NON_UNIQUE");
                            }
                            if (tableName.equals(currentTable)) {
                                columns.add(rs.getString("COLUMN_NAME"));
                            }
                        }
                    }
                }
            }
        }
        
        if (tableName == null || columns.isEmpty()) {
            return "-- 索引不存在或无法获取索引信息";
        }
        
        if (unique) {
            ddl.append("CREATE UNIQUE INDEX ");
        } else {
            ddl.append("CREATE INDEX ");
        }
        
        if (schema != null && !schema.isEmpty()) {
            ddl.append(quoteIdentifier(dbType, schema)).append(".");
        }
        ddl.append(quoteIdentifier(dbType, indexName))
           .append(" ON ")
           .append(quoteIdentifier(dbType, tableName))
           .append(" (");
        
        for (int i = 0; i < columns.size(); i++) {
            if (i > 0) ddl.append(", ");
            ddl.append(quoteIdentifier(dbType, columns.get(i)));
        }
        
        ddl.append(");");
        
        return ddl.toString();
    }
    
    private String generateProcedureDdl(Connection conn, DatabaseType dbType, String schema, String procedureName) throws SQLException {
        String sql;
        if (dbType == DatabaseType.ORACLE || dbType == DatabaseType.DM) {
            sql = "SELECT TEXT FROM ALL_SOURCE WHERE OWNER = ? AND NAME = ? AND TYPE = 'PROCEDURE' ORDER BY LINE";
        } else if (dbType == DatabaseType.MYSQL) {
            sql = "SELECT ROUTINE_DEFINITION FROM INFORMATION_SCHEMA.ROUTINES WHERE ROUTINE_SCHEMA = ? AND ROUTINE_NAME = ? AND ROUTINE_TYPE = 'PROCEDURE'";
        } else {
            return "-- 不支持的数据库类型";
        }
        
        StringBuilder ddl = new StringBuilder();
        
        if (dbType == DatabaseType.ORACLE || dbType == DatabaseType.DM) {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, schema);
                ps.setString(2, procedureName);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        ddl.append(rs.getString("TEXT"));
                    }
                }
            }
        } else if (dbType == DatabaseType.MYSQL) {
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, schema);
                ps.setString(2, procedureName);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        ddl.append(rs.getString("ROUTINE_DEFINITION"));
                    }
                }
            }
        }
        
        if (ddl.length() == 0) {
            return "-- 存储过程不存在或无法获取存储过程定义";
        }
        
        return ddl.toString();
    }
    
    private String generateTriggerDdl(Connection conn, DatabaseType dbType, String schema, String triggerName) throws SQLException {
        String sql;
        if (dbType == DatabaseType.ORACLE || dbType == DatabaseType.DM) {
            sql = "SELECT TRIGGER_BODY FROM ALL_TRIGGERS WHERE OWNER = ? AND TRIGGER_NAME = ?";
        } else if (dbType == DatabaseType.MYSQL) {
            sql = "SELECT ACTION_STATEMENT FROM INFORMATION_SCHEMA.TRIGGERS WHERE TRIGGER_SCHEMA = ? AND TRIGGER_NAME = ?";
        } else {
            return "-- 不支持的数据库类型";
        }
        
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, triggerName);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String triggerBody = rs.getString(1);
                    return String.format("CREATE OR REPLACE TRIGGER %s.%s\n%s;",
                        quoteIdentifier(dbType, schema),
                        quoteIdentifier(dbType, triggerName),
                        triggerBody);
                }
            }
        }
        return "-- 触发器不存在或无法获取触发器定义";
    }
    
    private String generateSynonymDdl(Connection conn, DatabaseType dbType, String schema, String synonymName) throws SQLException {
        if (dbType != DatabaseType.ORACLE && dbType != DatabaseType.DM) {
            return "-- 同义词仅支持Oracle和达梦数据库";
        }
        
        String sql = "SELECT TABLE_OWNER, TABLE_NAME FROM ALL_SYNONYMS WHERE OWNER = ? AND SYNONYM_NAME = ?";
        
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, synonymName);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String tableOwner = rs.getString("TABLE_OWNER");
                    String tableName = rs.getString("TABLE_NAME");
                    return String.format("CREATE OR REPLACE SYNONYM %s.%s FOR %s.%s;",
                        quoteIdentifier(dbType, schema),
                        quoteIdentifier(dbType, synonymName),
                        quoteIdentifier(dbType, tableOwner),
                        quoteIdentifier(dbType, tableName));
                }
            }
        }
        return "-- 同义词不存在或无法获取同义词定义";
    }
    
    private String quoteIdentifier(DatabaseType dbType, String identifier) {
        if (identifier == null) return "";
        
        switch (dbType) {
            case MYSQL:
                return "`" + identifier + "`";
            case ORACLE:
            case DM:
                return "\"" + identifier + "\"";
            default:
                return identifier;
        }
    }
    
    @Override
    public List<String> getSchemas(Long connectionId) {
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        
        try {
            Connection conn = connectionManager.getConnection(connectionId, 
                convertToDTO(config), dbType);
            DatabaseMetaData metaData = conn.getMetaData();
            
            List<String> schemas = new ArrayList<>();
            
            // 使用 JDBC 标准方法获取 Schema 列表
            try (ResultSet rs = metaData.getSchemas()) {
                while (rs.next()) {
                    String schemaName = rs.getString("TABLE_SCHEM");
                    if (schemaName != null && !schemaName.isEmpty()) {
                        schemas.add(schemaName);
                    }
                }
            }
            
            // 对于 MySQL，还需要从 INFORMATION_SCHEMA 获取数据库列表
            if (dbType == DatabaseType.MYSQL) {
                try (Statement stmt = conn.createStatement();
                     ResultSet rs = stmt.executeQuery("SELECT SCHEMA_NAME FROM INFORMATION_SCHEMA.SCHEMATA ORDER BY SCHEMA_NAME")) {
                    Set<String> mysqlSchemas = new LinkedHashSet<>();
                    while (rs.next()) {
                        String schemaName = rs.getString("SCHEMA_NAME");
                        if (schemaName != null && !schemaName.isEmpty()) {
                            mysqlSchemas.add(schemaName);
                        }
                    }
                    // 合并结果，去重
                    schemas.addAll(mysqlSchemas);
                    schemas = new ArrayList<>(new LinkedHashSet<>(schemas));
                }
            }
            
            // 排序
            Collections.sort(schemas);
            return schemas;
        } catch (SQLException e) {
            log.error("获取 Schema 列表失败", e);
            throw new RuntimeException("获取 Schema 列表失败: " + e.getMessage());
        }
    }
    
    private com.database.dto.ConnectionDTO convertToDTO(ConnectionConfig config) {
        com.database.dto.ConnectionDTO dto = new com.database.dto.ConnectionDTO();
        dto.setId(config.getId());
        dto.setName(config.getName());
        dto.setDatabaseType(config.getDatabaseType());
        dto.setHost(config.getHost());
        dto.setPort(config.getPort());
        dto.setDatabase(config.getDatabase());
        dto.setUsername(config.getUsername());
        dto.setPassword(config.getPassword());
        dto.setSchema(config.getSchema());
        dto.setAutoCommit(config.getAutoCommit());
        return dto;
    }
}

