package com.database.service.impl;

import com.database.enums.DatabaseType;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.DatabaseObjectService;
import com.database.util.ConnectionManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.OutputStream;
import java.math.BigDecimal;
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
            // 注意：metaData.getTables() 内部会创建 Statement，我们无法直接控制其超时
            // 但可以通过 Connection 级别的网络超时设置来间接控制
            // 这里先尝试获取表列表，如果超时会在后续的 SQLException 中捕获
            try (ResultSet rs = metaData.getTables(catalog, schemaPattern, tableNamePattern, types)) {
                while (rs.next()) {
                    Map<String, Object> table = new HashMap<>();
                    table.put("tableName", rs.getString("TABLE_NAME"));
                    table.put("tableType", rs.getString("TABLE_TYPE"));
                    table.put("schema", rs.getString("TABLE_SCHEM"));
                    String remarks = rs.getString("REMARKS");
                    table.put("remarks", remarks);
                    tables.add(table);
                }
            }
            
            // 如果通过 DatabaseMetaData 无法获取备注，使用 SQL 直接查询
            if (dbType == DatabaseType.ORACLE || dbType == DatabaseType.DM) {
                // Oracle/达梦：从 USER_TAB_COMMENTS 或 ALL_TAB_COMMENTS 获取备注
                String sql = dbType == DatabaseType.ORACLE 
                    ? "SELECT TABLE_NAME, COMMENTS FROM ALL_TAB_COMMENTS WHERE OWNER = ? AND TABLE_TYPE = 'TABLE'"
                    : "SELECT TABLE_NAME, COMMENTS FROM ALL_TAB_COMMENTS WHERE OWNER = ? AND TABLE_TYPE = 'TABLE'";
                
                Map<String, String> commentsMap = new HashMap<>();
                try (PreparedStatement ps = connectionManager.prepareStatementWithTimeout(conn, sql, dbType)) {
                    ps.setString(1, schemaPattern);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            String tableName = rs.getString("TABLE_NAME");
                            String comments = rs.getString("COMMENTS");
                            if (tableName != null && comments != null && !comments.trim().isEmpty()) {
                                commentsMap.put(tableName, comments);
                            }
                        }
                    }
                } catch (SQLException e) {
                    log.warn("获取表备注失败: {}", e.getMessage());
                }
                
                // 更新表的备注信息
                for (Map<String, Object> table : tables) {
                    String tableName = (String) table.get("tableName");
                    if (tableName != null && commentsMap.containsKey(tableName)) {
                        table.put("remarks", commentsMap.get(tableName));
                    }
                }
            } else if (dbType == DatabaseType.MYSQL) {
                // MySQL：从 INFORMATION_SCHEMA.TABLES 获取备注
                String sql = "SELECT TABLE_NAME, TABLE_COMMENT FROM INFORMATION_SCHEMA.TABLES " +
                             "WHERE TABLE_SCHEMA = ? AND TABLE_TYPE = 'BASE TABLE'";
                
                Map<String, String> commentsMap = new HashMap<>();
                try (PreparedStatement ps = connectionManager.prepareStatementWithTimeout(conn, sql, dbType)) {
                    ps.setString(1, schemaPattern);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            String tableName = rs.getString("TABLE_NAME");
                            String comments = rs.getString("TABLE_COMMENT");
                            if (tableName != null && comments != null && !comments.trim().isEmpty()) {
                                commentsMap.put(tableName, comments);
                            }
                        }
                    }
                } catch (SQLException e) {
                    log.warn("获取表备注失败: {}", e.getMessage());
                }
                
                // 更新表的备注信息
                for (Map<String, Object> table : tables) {
                    String tableName = (String) table.get("tableName");
                    if (tableName != null && commentsMap.containsKey(tableName)) {
                        table.put("remarks", commentsMap.get(tableName));
                    }
                }
            // @AI-Begin DbO02 20260717 Claude
            } else if (dbType == DatabaseType.GAUSSDB || dbType == DatabaseType.POSTGRESQL) {
            // @AI-End DbO02 20260717 Claude
                // GaussDB：优先从 pg_catalog 获取表备注（更可靠）
                // 备注存储在 pg_description(objsubid=0)
                String schemaToUse = schemaPattern;
                if (schemaToUse == null || schemaToUse.trim().isEmpty()) {
                    try {
                        schemaToUse = conn.getSchema();
                    } catch (Exception ignored) { }
                }
                if (schemaToUse != null && !schemaToUse.trim().isEmpty()) {
                    String sql = "SELECT c.relname AS table_name, d.description AS comments " +
                            "FROM pg_catalog.pg_class c " +
                            "JOIN pg_catalog.pg_namespace n ON n.oid = c.relnamespace " +
                            "LEFT JOIN pg_catalog.pg_description d ON d.objoid = c.oid AND d.objsubid = 0 " +
                            "WHERE c.relkind IN ('r','p') AND n.nspname = ?";
                    Map<String, String> commentsMap = new HashMap<>();
                    try (PreparedStatement ps = connectionManager.prepareStatementWithTimeout(conn, sql, dbType)) {
                        ps.setString(1, schemaToUse);
                        try (ResultSet rs = ps.executeQuery()) {
                            while (rs.next()) {
                                String tableName = rs.getString("table_name");
                                String comments = rs.getString("comments");
                                if (tableName != null && comments != null && !comments.trim().isEmpty()) {
                                    commentsMap.put(tableName, comments);
                                }
                            }
                        }
                    } catch (SQLException e) {
                        log.warn("获取GaussDB表备注失败: {}", e.getMessage());
                    }
                    for (Map<String, Object> table : tables) {
                        String tableName = (String) table.get("tableName");
                        if (tableName != null && commentsMap.containsKey(tableName)) {
                            table.put("remarks", commentsMap.get(tableName));
                        }
                    }
                }
            }
            
            return tables;
        } catch (SQLException e) {
            log.error("获取表列表失败: connectionId={}, schema={}, error={}", connectionId, schema, e.getMessage(), e);
            String errorMessage = extractConnectionErrorMessage(e);
            throw new RuntimeException("获取表列表失败: " + errorMessage);
        } catch (Exception e) {
            log.error("获取表列表时发生未知错误: connectionId={}, schema={}", connectionId, schema, e);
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
            String errorMessage = extractConnectionErrorMessage(e);
            throw new RuntimeException("获取视图列表失败: " + errorMessage);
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
            
            // 如果 tableName 为 null，使用 SQL 直接查询（更可靠）
            if (tableName == null) {
                String sql;
                if (dbType == DatabaseType.ORACLE) {
                    sql = "SELECT i.INDEX_NAME, i.TABLE_NAME, ic.COLUMN_NAME, " +
                          "CASE WHEN i.UNIQUENESS = 'UNIQUE' THEN 0 ELSE 1 END AS NON_UNIQUE, " +
                          "i.INDEX_TYPE " +
                          "FROM ALL_INDEXES i " +
                          "INNER JOIN ALL_IND_COLUMNS ic ON i.OWNER = ic.INDEX_OWNER AND i.INDEX_NAME = ic.INDEX_NAME " +
                          "WHERE i.OWNER = ? " +
                          "AND i.TABLE_OWNER = ? " +
                          "ORDER BY i.INDEX_NAME, ic.COLUMN_POSITION";
                } else if (dbType == DatabaseType.MYSQL) {
                    sql = "SELECT s.INDEX_NAME, s.TABLE_NAME, s.COLUMN_NAME, " +
                          "CASE WHEN s.NON_UNIQUE = 0 THEN 0 ELSE 1 END AS NON_UNIQUE, " +
                          "s.INDEX_TYPE " +
                          "FROM INFORMATION_SCHEMA.STATISTICS s " +
                          "WHERE s.TABLE_SCHEMA = ? " +
                          "ORDER BY s.INDEX_NAME, s.SEQ_IN_INDEX";
                } else if (dbType == DatabaseType.DM) {
                    sql = "SELECT i.INDEX_NAME, i.TABLE_NAME, ic.COLUMN_NAME, " +
                          "CASE WHEN i.UNIQUENESS = 'UNIQUE' THEN 0 ELSE 1 END AS NON_UNIQUE, " +
                          "i.INDEX_TYPE " +
                          "FROM ALL_INDEXES i " +
                          "INNER JOIN ALL_IND_COLUMNS ic ON i.OWNER = ic.INDEX_OWNER AND i.INDEX_NAME = ic.INDEX_NAME " +
                          "WHERE i.OWNER = ? " +
                          "AND i.TABLE_OWNER = ? " +
                          "ORDER BY i.INDEX_NAME, ic.COLUMN_POSITION";
                } else {
                    // 其他数据库类型，使用 DatabaseMetaData
                    try (ResultSet rs = metaData.getIndexInfo(catalog, schemaPattern, null, false, true)) {
                        while (rs.next()) {
                            String indexName = rs.getString("INDEX_NAME");
                            if (indexName == null) {
                                continue;
                            }
                            short indexType = rs.getShort("TYPE");
                            if (indexType == DatabaseMetaData.tableIndexStatistic) {
                                continue;
                            }
                            Map<String, Object> index = new HashMap<>();
                            index.put("indexName", indexName);
                            index.put("tableName", rs.getString("TABLE_NAME"));
                            index.put("columnName", rs.getString("COLUMN_NAME"));
                            index.put("nonUnique", rs.getBoolean("NON_UNIQUE"));
                            index.put("type", indexType);
                            indexes.add(index);
                        }
                    }
                    return indexes;
                }
                
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, schemaPattern);
                    if (dbType == DatabaseType.ORACLE || dbType == DatabaseType.DM) {
                        ps.setString(2, schemaPattern);
                    }
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            Map<String, Object> index = new HashMap<>();
                            index.put("indexName", rs.getString("INDEX_NAME"));
                            index.put("tableName", rs.getString("TABLE_NAME"));
                            index.put("columnName", rs.getString("COLUMN_NAME"));
                            index.put("nonUnique", rs.getBoolean("NON_UNIQUE"));
                            try {
                                index.put("type", rs.getShort("INDEX_TYPE"));
                            } catch (SQLException e) {
                                index.put("type", 0);
                            }
                            indexes.add(index);
                        }
                    }
                }
            } else {
                // 指定了 tableName，使用 DatabaseMetaData
                try (ResultSet rs = metaData.getIndexInfo(catalog, schemaPattern, tableName, false, true)) {
                    while (rs.next()) {
                        String indexName = rs.getString("INDEX_NAME");
                        if (indexName == null) {
                            continue;
                        }
                        short indexType = rs.getShort("TYPE");
                        if (indexType == DatabaseMetaData.tableIndexStatistic) {
                            continue;
                        }
                        Map<String, Object> index = new HashMap<>();
                        index.put("indexName", indexName);
                        index.put("tableName", rs.getString("TABLE_NAME"));
                        index.put("columnName", rs.getString("COLUMN_NAME"));
                        index.put("nonUnique", rs.getBoolean("NON_UNIQUE"));
                        index.put("type", indexType);
                        indexes.add(index);
                    }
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
            
            // 只需要当前用户下的同义词，统一使用低权限视图 USER_SYNONYMS
            // Oracle 与 达梦均兼容 USER_SYNONYMS 视图（当前会话用户下的同义词）
            String sql = "SELECT SYNONYM_NAME, TABLE_OWNER, TABLE_NAME FROM USER_SYNONYMS";
            List<Map<String, Object>> synonyms = new ArrayList<>();
            
            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> synonym = new HashMap<>();
                    synonym.put("synonymName", rs.getString("SYNONYM_NAME"));
                    synonym.put("tableOwner", rs.getString("TABLE_OWNER"));
                    synonym.put("tableName", rs.getString("TABLE_NAME"));
                    synonyms.add(synonym);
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
            // @AI-Begin DbO03 20260717 Claude
            } else if (dbType == DatabaseType.GAUSSDB || dbType == DatabaseType.POSTGRESQL) {
            // @AI-End DbO03 20260717 Claude
                // GaussDB：information_schema.triggers
                sql = "SELECT TRIGGER_NAME, EVENT_MANIPULATION, EVENT_OBJECT_TABLE, ACTION_TIMING " +
                      "FROM INFORMATION_SCHEMA.TRIGGERS WHERE TRIGGER_SCHEMA = ?";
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
    public List<Map<String, Object>> getSequences(Long connectionId, String schema) {
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        
        // Oracle、DM、GaussDB支持序列，MySQL不支持
        if (dbType == DatabaseType.MYSQL) {
            return Collections.emptyList();
        }
        
        try {
            Connection conn = connectionManager.getConnection(connectionId, 
                convertToDTO(config), dbType);
            
            String sql;
            String schemaPattern = schema != null ? schema : config.getSchema();
            
            List<Map<String, Object>> sequences = new ArrayList<>();
            
            if (dbType == DatabaseType.ORACLE) {
                sql = "SELECT SEQUENCE_NAME, MIN_VALUE, MAX_VALUE, INCREMENT_BY, CYCLE_FLAG, ORDER_FLAG, CACHE_SIZE, LAST_NUMBER " +
                      "FROM ALL_SEQUENCES WHERE SEQUENCE_OWNER = ? ORDER BY SEQUENCE_NAME";
            } else if (dbType == DatabaseType.DM) {
                sql = "SELECT SEQUENCE_NAME, MIN_VALUE, MAX_VALUE, INCREMENT_BY, CYCLE_FLAG, ORDER_FLAG, CACHE_SIZE, LAST_NUMBER " +
                      "FROM DBA_SEQUENCES WHERE SEQUENCE_OWNER = ? ORDER BY SEQUENCE_NAME";
            // @AI-Begin DbO04 20260717 Claude
            } else if (dbType == DatabaseType.GAUSSDB || dbType == DatabaseType.POSTGRESQL) {
            // @AI-End DbO04 20260717 Claude
                sql = "SELECT sequence_name, min_value, max_value, increment, cycle, cache_size, last_value " +
                      "FROM information_schema.sequences WHERE sequence_schema = ? ORDER BY sequence_name";
            } else {
                return Collections.emptyList();
            }
            
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, schemaPattern);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        Map<String, Object> sequence = new HashMap<>();
                        // @AI-Begin DbO05 20260717 Claude
                        if (dbType == DatabaseType.GAUSSDB || dbType == DatabaseType.POSTGRESQL) {
                        // @AI-End DbO05 20260717 Claude
                            sequence.put("sequenceName", rs.getString("sequence_name"));
                            sequence.put("minValue", rs.getBigDecimal("min_value"));
                            sequence.put("maxValue", rs.getBigDecimal("max_value"));
                            sequence.put("incrementBy", rs.getBigDecimal("increment"));
                            sequence.put("cycleFlag", rs.getString("cycle"));
                            sequence.put("cacheSize", rs.getBigDecimal("cache_size"));
                            sequence.put("lastNumber", rs.getBigDecimal("last_value"));
                        } else {
                            sequence.put("sequenceName", rs.getString("SEQUENCE_NAME"));
                            sequence.put("minValue", rs.getBigDecimal("MIN_VALUE"));
                            sequence.put("maxValue", rs.getBigDecimal("MAX_VALUE"));
                            sequence.put("incrementBy", rs.getBigDecimal("INCREMENT_BY"));
                            sequence.put("cycleFlag", rs.getString("CYCLE_FLAG"));
                            sequence.put("orderFlag", rs.getString("ORDER_FLAG"));
                            sequence.put("cacheSize", rs.getBigDecimal("CACHE_SIZE"));
                            sequence.put("lastNumber", rs.getBigDecimal("LAST_NUMBER"));
                        }
                        sequence.put("schema", schemaPattern);
                        sequences.add(sequence);
                    }
                }
            }
            return sequences;
        } catch (SQLException e) {
            log.error("获取序列列表失败", e);
            throw new RuntimeException("获取序列列表失败: " + e.getMessage());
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
            
            log.info("获取表结构: connectionId={}, schema={}, tableName={}, dbType={}", 
                connectionId, schemaPattern, tableName, dbType);
            
            Map<String, Object> structure = new HashMap<>();
            List<Map<String, Object>> columns = new ArrayList<>();
            
            // 对于Oracle/DM数据库，表名通常是大写的，需要转换
            String actualTableName = tableName;
            String actualSchemaPattern = schemaPattern;
            if (dbType == DatabaseType.ORACLE || dbType == DatabaseType.DM) {
                actualTableName = tableName.toUpperCase();
                if (actualSchemaPattern != null) {
                    actualSchemaPattern = actualSchemaPattern.toUpperCase();
                }
                if (!actualTableName.equals(tableName)) {
                    log.info("Oracle/DM数据库，将表名转换为大写: {} -> {}", tableName, actualTableName);
                }
            }
            
            // 首先尝试使用 DatabaseMetaData 获取字段
            log.debug("尝试使用 DatabaseMetaData.getColumns: catalog={}, schemaPattern={}, tableName={}", 
                catalog, actualSchemaPattern, actualTableName);
            try (ResultSet rs = metaData.getColumns(catalog, actualSchemaPattern, actualTableName, "%")) {
                int count = 0;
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
                    count++;
                }
                log.debug("DatabaseMetaData.getColumns 返回 {} 个字段", count);
            } catch (SQLException e) {
                log.warn("DatabaseMetaData.getColumns 异常: {}", e.getMessage());
            }
            
            // 如果 DatabaseMetaData 返回空，尝试使用 SQL 直接查询（针对不同数据库类型）
            if (columns.isEmpty()) {
                log.warn("DatabaseMetaData 未返回字段，尝试使用 SQL 直接查询: tableName={}, schema={}, dbType={}", 
                    actualTableName, schemaPattern, dbType);
                columns = getColumnsBySql(conn, dbType, actualSchemaPattern, actualTableName);
            }
            
            if (columns.isEmpty()) {
                log.warn("无法获取表字段信息: tableName={}, schema={}, dbType={}", 
                    tableName, schemaPattern, dbType);
            } else {
                log.debug("成功获取 {} 个字段: tableName={}", columns.size(), tableName);
            }
            
            // 如果通过 DatabaseMetaData 无法获取字段备注，使用 SQL 直接查询
            if (dbType == DatabaseType.ORACLE || dbType == DatabaseType.DM) {
                // Oracle/达梦：从 ALL_COL_COMMENTS 获取字段备注
                String sql = "SELECT COLUMN_NAME, COMMENTS FROM ALL_COL_COMMENTS " +
                             "WHERE OWNER = ? AND TABLE_NAME = ?";
                
                Map<String, String> commentsMap = new HashMap<>();
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, actualSchemaPattern);
                    ps.setString(2, actualTableName);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            String columnName = rs.getString("COLUMN_NAME");
                            String comments = rs.getString("COMMENTS");
                            if (columnName != null && comments != null && !comments.trim().isEmpty()) {
                                commentsMap.put(columnName, comments);
                            }
                        }
                    }
                } catch (SQLException e) {
                    log.warn("获取字段备注失败: {}", e.getMessage());
                }
                
                // Oracle：从 ALL_TAB_COLUMNS 获取 CHAR_USED 信息（用于确定 VARCHAR2/NVARCHAR2 的长度单位）
                Map<String, String> charUsedMap = new HashMap<>();
                if (dbType == DatabaseType.ORACLE) {
                    String charUsedSql = "SELECT COLUMN_NAME, CHAR_USED FROM ALL_TAB_COLUMNS " +
                                        "WHERE OWNER = ? AND TABLE_NAME = ?";
                    try (PreparedStatement ps = conn.prepareStatement(charUsedSql)) {
                        ps.setString(1, actualSchemaPattern);
                        ps.setString(2, actualTableName);
                        try (ResultSet rs = ps.executeQuery()) {
                            while (rs.next()) {
                                String columnName = rs.getString("COLUMN_NAME");
                                String charUsed = rs.getString("CHAR_USED");
                                if (columnName != null && charUsed != null) {
                                    charUsedMap.put(columnName, charUsed);
                                }
                            }
                        }
                    } catch (SQLException e) {
                        log.warn("获取CHAR_USED信息失败: {}", e.getMessage());
                    }
                }
                
                // 更新字段的备注信息和CHAR_USED信息
                for (Map<String, Object> column : columns) {
                    String columnName = (String) column.get("columnName");
                    if (columnName != null) {
                        if (commentsMap.containsKey(columnName)) {
                            column.put("remarks", commentsMap.get(columnName));
                        }
                        if (charUsedMap.containsKey(columnName)) {
                            column.put("charUsed", charUsedMap.get(columnName));
                        }
                    }
                }
            } else if (dbType == DatabaseType.MYSQL) {
                // MySQL：从 INFORMATION_SCHEMA.COLUMNS 获取字段备注
                String sql = "SELECT COLUMN_NAME, COLUMN_COMMENT FROM INFORMATION_SCHEMA.COLUMNS " +
                             "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?";
                
                Map<String, String> commentsMap = new HashMap<>();
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, schemaPattern);
                    ps.setString(2, tableName);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            String columnName = rs.getString("COLUMN_NAME");
                            String comments = rs.getString("COLUMN_COMMENT");
                            if (columnName != null && comments != null && !comments.trim().isEmpty()) {
                                commentsMap.put(columnName, comments);
                            }
                        }
                    }
                } catch (SQLException e) {
                    log.warn("获取字段备注失败: {}", e.getMessage());
                }
                
                // 更新字段的备注信息
                for (Map<String, Object> column : columns) {
                    String columnName = (String) column.get("columnName");
                    if (columnName != null && commentsMap.containsKey(columnName)) {
                        column.put("remarks", commentsMap.get(columnName));
                    }
                }
            // @AI-Begin P1aRw 20260721 Claude
            } else if (dbType == DatabaseType.GAUSSDB || dbType == DatabaseType.POSTGRESQL) {
            // @AI-End P1aRw 20260721 Claude
                // GaussDB：从 pg_catalog 获取字段备注
                String schemaToUse = schemaPattern;
                if (schemaToUse == null || schemaToUse.trim().isEmpty()) {
                    try {
                        schemaToUse = conn.getSchema();
                    } catch (Exception ignored) { }
                }
                if (schemaToUse != null && !schemaToUse.trim().isEmpty()) {
                    String sql = "SELECT a.attname AS column_name, d.description AS comments " +
                            "FROM pg_catalog.pg_attribute a " +
                            "JOIN pg_catalog.pg_class c ON a.attrelid = c.oid " +
                            "JOIN pg_catalog.pg_namespace n ON n.oid = c.relnamespace " +
                            "LEFT JOIN pg_catalog.pg_description d ON d.objoid = c.oid AND d.objsubid = a.attnum " +
                            "WHERE n.nspname = ? AND c.relname = ? AND a.attnum > 0 AND NOT a.attisdropped";
                    Map<String, String> commentsMap = new HashMap<>();
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setString(1, schemaToUse);
                        ps.setString(2, tableName);
                        try (ResultSet rs = ps.executeQuery()) {
                            while (rs.next()) {
                                String col = rs.getString("column_name");
                                String comments = rs.getString("comments");
                                if (col != null && comments != null && !comments.trim().isEmpty()) {
                                    commentsMap.put(col, comments);
                                }
                            }
                        }
                    } catch (SQLException e) {
                        log.warn("获取GaussDB字段备注失败: {}", e.getMessage());
                    }
                    for (Map<String, Object> column : columns) {
                        String columnName = (String) column.get("columnName");
                        if (columnName != null && commentsMap.containsKey(columnName)) {
                            column.put("remarks", commentsMap.get(columnName));
                        }
                    }
                }
            }
            
            structure.put("tableName", actualTableName);
            structure.put("columns", columns);
            
            // 如果字段为空，记录警告日志
            if (columns.isEmpty()) {
                log.warn("表结构字段列表为空: connectionId={}, schema={}, tableName={}, dbType={}", 
                    connectionId, schemaPattern, tableName, dbType);
            }
            
            // 获取主键
            List<String> primaryKeys = new ArrayList<>();
            try (ResultSet rs = metaData.getPrimaryKeys(catalog, actualSchemaPattern, actualTableName)) {
                while (rs.next()) {
                    primaryKeys.add(rs.getString("COLUMN_NAME"));
                }
            }
            if (primaryKeys.isEmpty() && (dbType == DatabaseType.ORACLE || dbType == DatabaseType.DM)) {
                primaryKeys = getPrimaryKeysBySql(conn, dbType, actualSchemaPattern, actualTableName);
                if (!primaryKeys.isEmpty()) {
                    log.info("通过 SQL 查询获取主键: schema={}, table={}, keys={}",
                        actualSchemaPattern, actualTableName, primaryKeys);
                }
            }
            structure.put("primaryKeys", primaryKeys);
            
            // 获取索引
            List<Map<String, Object>> indexes = new ArrayList<>();
            try (ResultSet rs = metaData.getIndexInfo(catalog, actualSchemaPattern, actualTableName, false, true)) {
                Map<String, Map<String, Object>> indexMap = new LinkedHashMap<>();
                while (rs.next()) {
                    String indexName = rs.getString("INDEX_NAME");
                    if (indexName == null) {
                        continue;
                    }
                    
                    // 跳过统计信息类型的索引
                    short indexType = rs.getShort("TYPE");
                    if (indexType == DatabaseMetaData.tableIndexStatistic) {
                        continue;
                    }
                    
                    String columnName = rs.getString("COLUMN_NAME");
                    if (columnName == null) {
                        continue;
                    }
                    
                    Map<String, Object> index = indexMap.get(indexName);
                    if (index == null) {
                        index = new HashMap<>();
                        index.put("indexName", indexName);
                        index.put("tableName", rs.getString("TABLE_NAME"));
                        index.put("nonUnique", rs.getBoolean("NON_UNIQUE"));
                        index.put("type", indexType);
                        List<String> indexColumns = new ArrayList<>();
                        indexColumns.add(columnName);
                        index.put("columns", indexColumns);
                        indexMap.put(indexName, index);
                    } else {
                        // 同一索引的下一列
                        @SuppressWarnings("unchecked")
                        List<String> indexColumns = (List<String>) index.get("columns");
                        if (!indexColumns.contains(columnName)) {
                            indexColumns.add(columnName);
                        }
                    }
                }
                
                // 过滤掉主键索引
                for (Map.Entry<String, Map<String, Object>> entry : indexMap.entrySet()) {
                    Map<String, Object> index = entry.getValue();
                    @SuppressWarnings("unchecked")
                    List<String> indexColumns = (List<String>) index.get("columns");
                    boolean isUnique = !(Boolean) index.get("nonUnique");
                    
                    // 判断是否为主键索引：
                    // 1. 索引是唯一的
                    // 2. 索引的所有列都在主键列表中
                    // 3. 索引的列数等于主键数（确保完全匹配）
                    boolean isPrimaryKeyIndex = false;
                    if (isUnique && !primaryKeys.isEmpty() && 
                        indexColumns.size() == primaryKeys.size() &&
                        primaryKeys.containsAll(indexColumns)) {
                        isPrimaryKeyIndex = true;
                    }
                    
                    // 只过滤明确匹配主键列的索引，不过滤名称
                    // 因为有些索引名可能包含 PRIMARY 但不是主键索引
                    if (!isPrimaryKeyIndex) {
                        indexes.add(index);
                    }
                }
            } catch (SQLException e) {
                log.warn("获取索引失败: {}", e.getMessage());
            }
            structure.put("indexes", indexes);
            
            // 获取检查约束
            List<Map<String, Object>> checkConstraints = new ArrayList<>();
            try {
                String sql;
                if (dbType == DatabaseType.ORACLE) {
                    sql = "SELECT CONSTRAINT_NAME, SEARCH_CONDITION FROM ALL_CONSTRAINTS " +
                          "WHERE OWNER = ? AND TABLE_NAME = ? AND CONSTRAINT_TYPE = 'C'";
                // @AI-Begin P2cCk 20260721 Claude
                } else if (dbType == DatabaseType.MYSQL || dbType == DatabaseType.POSTGRESQL) {
                // @AI-End P2cCk 20260721 Claude
                    sql = "SELECT cc.CONSTRAINT_NAME, cc.CHECK_CLAUSE " +
                          "FROM INFORMATION_SCHEMA.CHECK_CONSTRAINTS cc " +
                          "INNER JOIN INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc " +
                          "ON cc.CONSTRAINT_NAME = tc.CONSTRAINT_NAME " +
                          "AND cc.CONSTRAINT_SCHEMA = tc.CONSTRAINT_SCHEMA " +
                          "WHERE tc.CONSTRAINT_SCHEMA = ? AND tc.TABLE_NAME = ?";
                } else if (dbType == DatabaseType.DM) {
                    sql = "SELECT CONSTRAINT_NAME, SEARCH_CONDITION FROM ALL_CONSTRAINTS " +
                          "WHERE OWNER = ? AND TABLE_NAME = ? AND CONSTRAINT_TYPE = 'C'";
                } else {
                    sql = null;
                }
                
                if (sql != null) {
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        // @AI-Begin P2cBd 20260721 Claude
                        ps.setString(1, (dbType == DatabaseType.MYSQL || dbType == DatabaseType.POSTGRESQL) ? schemaPattern : actualSchemaPattern);
                        ps.setString(2, (dbType == DatabaseType.MYSQL || dbType == DatabaseType.POSTGRESQL) ? tableName : actualTableName);
                        // @AI-End P2cBd 20260721 Claude
                        try (ResultSet rs = ps.executeQuery()) {
                            while (rs.next()) {
                                Map<String, Object> constraint = new HashMap<>();
                                constraint.put("constraintName", rs.getString(1));
                                constraint.put("checkCondition", rs.getString(2));
                                checkConstraints.add(constraint);
                            }
                        }
                    }
                }
            } catch (SQLException e) {
                log.warn("获取检查约束失败: {}", e.getMessage());
            }
            structure.put("checkConstraints", checkConstraints);
            
            // 获取触发器
            List<Map<String, Object>> triggers = new ArrayList<>();
            try {
                String sql;
                if (dbType == DatabaseType.ORACLE) {
                    sql = "SELECT TRIGGER_NAME, TRIGGER_TYPE, TRIGGERING_EVENT, STATUS FROM ALL_TRIGGERS " +
                          "WHERE OWNER = ? AND TABLE_NAME = ?";
                // @AI-Begin P3tRg 20260721 Claude
                } else if (dbType == DatabaseType.MYSQL || dbType == DatabaseType.POSTGRESQL) {
                // @AI-End P3tRg 20260721 Claude
                    sql = "SELECT TRIGGER_NAME, EVENT_MANIPULATION, EVENT_OBJECT_TABLE, ACTION_TIMING, ACTION_STATEMENT " +
                          "FROM INFORMATION_SCHEMA.TRIGGERS WHERE TRIGGER_SCHEMA = ? AND EVENT_OBJECT_TABLE = ?";
                } else if (dbType == DatabaseType.DM) {
                    sql = "SELECT TRIGGER_NAME, TABLE_NAME, TRIGGERING_EVENT, STATUS FROM ALL_TRIGGERS " +
                          "WHERE OWNER = ? AND TABLE_NAME = ?";
                } else {
                    sql = null;
                }
                
                if (sql != null) {
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        // @AI-Begin P3tBd 20260721 Claude
                        ps.setString(1, (dbType == DatabaseType.MYSQL || dbType == DatabaseType.POSTGRESQL) ? schemaPattern : actualSchemaPattern);
                        ps.setString(2, (dbType == DatabaseType.MYSQL || dbType == DatabaseType.POSTGRESQL) ? tableName : actualTableName);
                        // @AI-End P3tBd 20260721 Claude
                        try (ResultSet rs = ps.executeQuery()) {
                            while (rs.next()) {
                                Map<String, Object> trigger = new HashMap<>();
                                trigger.put("triggerName", rs.getString(1));
                                // @AI-Begin P3tMp 20260721 Claude
                                if (dbType == DatabaseType.MYSQL || dbType == DatabaseType.POSTGRESQL) {
                                // @AI-End P3tMp 20260721 Claude
                                    trigger.put("triggerType", rs.getString(2)); // EVENT_MANIPULATION
                                    trigger.put("tableName", rs.getString(3));
                                    trigger.put("actionTiming", rs.getString(4)); // ACTION_TIMING
                                    trigger.put("actionStatement", rs.getString(5));
                                } else if (dbType == DatabaseType.DM) {
                                    trigger.put("triggerType", "TRIGGER");
                                    trigger.put("tableName", rs.getString(2));
                                    trigger.put("triggeringEvent", rs.getString(3));
                                    trigger.put("status", rs.getString(4));
                                } else {
                                    trigger.put("triggerType", rs.getString(2));
                                    trigger.put("tableName", tableName);
                                    trigger.put("triggeringEvent", rs.getString(3));
                                    trigger.put("status", rs.getString(4));
                                }
                                triggers.add(trigger);
                            }
                        }
                    }
                }
            } catch (SQLException e) {
                log.warn("获取触发器失败: {}", e.getMessage());
            }
            structure.put("triggers", triggers);
            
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
                case "sequence":
                    return generateSequenceDdl(conn, dbType, schemaPattern, objectName);
                default:
                    throw new RuntimeException("不支持的对象类型: " + objectType);
            }
        } catch (SQLException e) {
            log.error("生成DDL失败", e);
            throw new RuntimeException("生成DDL失败: " + e.getMessage());
        }
    }
    
    private String generateTableDdl(Long connectionId, Connection conn, DatabaseType dbType, String schema, String tableName) throws SQLException {
        // Oracle数据库：优先使用DBMS_METADATA.GET_DDL生成DDL，确保与PL/SQL生成的格式一致
        if (dbType == DatabaseType.ORACLE) {
            try {
                // 设置DBMS_METADATA的会话参数，生成更简洁的DDL
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute("BEGIN DBMS_METADATA.SET_TRANSFORM_PARAM(DBMS_METADATA.SESSION_TRANSFORM, 'SQLTERMINATOR', TRUE); END;");
                    stmt.execute("BEGIN DBMS_METADATA.SET_TRANSFORM_PARAM(DBMS_METADATA.SESSION_TRANSFORM, 'PRETTY', TRUE); END;");
                    stmt.execute("BEGIN DBMS_METADATA.SET_TRANSFORM_PARAM(DBMS_METADATA.SESSION_TRANSFORM, 'SEGMENT_ATTRIBUTES', FALSE); END;");
                    stmt.execute("BEGIN DBMS_METADATA.SET_TRANSFORM_PARAM(DBMS_METADATA.SESSION_TRANSFORM, 'STORAGE', FALSE); END;");
                }
                
                String sql = "SELECT DBMS_METADATA.GET_DDL('TABLE', ?, ?) AS DDL FROM DUAL";
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, tableName);
                    ps.setString(2, schema);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            String ddl = rs.getString("DDL");
                            if (ddl != null && !ddl.trim().isEmpty()) {
                                return ddl.trim();
                            }
                        }
                    }
                }
            } catch (SQLException e) {
                log.warn("使用DBMS_METADATA.GET_DDL生成DDL失败，回退到手动构建方式: {}", e.getMessage());
                // 如果DBMS_METADATA失败，继续使用手动构建方式
            }
        }
        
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
                
                // Oracle数据库：对于VARCHAR2和NVARCHAR2类型，根据CHAR_USED添加长度单位（必须在括号内）
                if (dbType == DatabaseType.ORACLE) {
                    String typeName = (String) column.get("typeName");
                    String charUsed = (String) column.get("charUsed");
                    if (typeName != null && charUsed != null) {
                        if ("VARCHAR2".equalsIgnoreCase(typeName) || "NVARCHAR2".equalsIgnoreCase(typeName)) {
                            if ("B".equals(charUsed)) {
                                // 字节类型，添加 BYTE
                                ddl.append(" BYTE");
                            } else if ("C".equals(charUsed)) {
                                // 字符类型，添加 CHAR
                                ddl.append(" CHAR");
                            }
                        }
                    }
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
        // @AI-Begin q7Xm4 20261016 Claude Code
        // Oracle/达梦：优先 DBMS_METADATA.GET_DDL（达梦 ALL_VIEWS.TEXT 实测可能取不到；
        // Oracle 上也可避免 LONG 列读取截断），失败或为空时再回退 ALL_VIEWS.TEXT
        if (dbType == DatabaseType.ORACLE || dbType == DatabaseType.DM) {
            String metadataDdl = getViewDdlFromDbmsMetadata(conn, dbType, schema, viewName);
            if (metadataDdl != null && !metadataDdl.trim().isEmpty()) {
                return metadataDdl.trim();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT TEXT FROM ALL_VIEWS WHERE OWNER = ? AND VIEW_NAME = ?")) {
                ps.setString(1, schema);
                ps.setString(2, viewName);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String viewDefinition = rs.getString(1);
                        if (viewDefinition != null && !viewDefinition.trim().isEmpty()) {
                            return String.format("CREATE OR REPLACE VIEW %s.%s AS\n%s;",
                                    quoteIdentifier(dbType, schema),
                                    quoteIdentifier(dbType, viewName),
                                    viewDefinition);
                        }
                    }
                }
            }
            return "-- 视图不存在或无法获取视图定义";
        }
        // @AI-End q7Xm4 20261016 Claude Code

        String sql;
        if (dbType == DatabaseType.MYSQL) {
            sql = "SELECT VIEW_DEFINITION FROM INFORMATION_SCHEMA.VIEWS WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?";
        // @AI-Begin P4vDl 20260721 Claude
        } else if (dbType == DatabaseType.GAUSSDB || dbType == DatabaseType.POSTGRESQL) {
        // @AI-End P4vDl 20260721 Claude
            // GaussDB：information_schema.views / pg_views
            // 优先信息架构（通用），若取不到再尝试 pg_views
            String viewDef = null;
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT VIEW_DEFINITION FROM INFORMATION_SCHEMA.VIEWS WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?")) {
                ps.setString(1, schema);
                ps.setString(2, viewName);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        viewDef = rs.getString(1);
                    }
                }
            } catch (SQLException ignored) { }
            if (viewDef == null || viewDef.trim().isEmpty()) {
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT definition FROM pg_views WHERE schemaname = ? AND viewname = ?")) {
                    ps.setString(1, schema);
                    ps.setString(2, viewName);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            viewDef = rs.getString(1);
                        }
                    }
                } catch (SQLException ignored) { }
            }
            if (viewDef != null && !viewDef.trim().isEmpty()) {
                return String.format("CREATE OR REPLACE VIEW %s.%s AS\n%s;",
                        quoteIdentifier(dbType, schema),
                        quoteIdentifier(dbType, viewName),
                        viewDef);
            }
            return "-- 视图不存在或无法获取视图定义";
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

    // @AI-Begin q7Xm4 20261016 Claude Code
    /**
     * 通过 DBMS_METADATA.GET_DDL 获取视图定义（Oracle/达梦）。
     * schema 为空时使用两参数版本，按当前会话 schema 解析（与用户在客户端手工执行的语句一致）；
     * 达梦不设置 transform 参数（裸 GET_DDL 已验证可用），任何异常返回 null 交由上层回退。
     */
    private String getViewDdlFromDbmsMetadata(Connection conn, DatabaseType dbType, String schema, String viewName) {
        try {
            if (dbType == DatabaseType.ORACLE) {
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute("BEGIN DBMS_METADATA.SET_TRANSFORM_PARAM(DBMS_METADATA.SESSION_TRANSFORM, 'SQLTERMINATOR', TRUE); END;");
                    stmt.execute("BEGIN DBMS_METADATA.SET_TRANSFORM_PARAM(DBMS_METADATA.SESSION_TRANSFORM, 'PRETTY', TRUE); END;");
                    stmt.execute("BEGIN DBMS_METADATA.SET_TRANSFORM_PARAM(DBMS_METADATA.SESSION_TRANSFORM, 'SEGMENT_ATTRIBUTES', FALSE); END;");
                    stmt.execute("BEGIN DBMS_METADATA.SET_TRANSFORM_PARAM(DBMS_METADATA.SESSION_TRANSFORM, 'STORAGE', FALSE); END;");
                }
            }
            String ddlSql = (schema == null || schema.isEmpty())
                    ? "SELECT DBMS_METADATA.GET_DDL('VIEW', ?) AS DDL FROM DUAL"
                    : "SELECT DBMS_METADATA.GET_DDL('VIEW', ?, ?) AS DDL FROM DUAL";
            try (PreparedStatement ps = conn.prepareStatement(ddlSql)) {
                ps.setString(1, viewName);
                if (schema != null && !schema.isEmpty()) {
                    ps.setString(2, schema);
                }
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getString("DDL");
                    }
                }
            }
        } catch (SQLException e) {
            log.warn("使用DBMS_METADATA.GET_DDL获取视图DDL失败，回退ALL_VIEWS: {}", e.getMessage());
        }
        return null;
    }
    // @AI-End q7Xm4 20261016 Claude Code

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
        // GaussDB：优先从 pg_catalog 获取完整定义（更接近真实 DDL）
        // @AI-Begin P5pDl 20260721 Claude
        if (dbType == DatabaseType.GAUSSDB || dbType == DatabaseType.POSTGRESQL) {
        // @AI-End P5pDl 20260721 Claude
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT pg_get_functiondef(p.oid) AS ddl " +
                            "FROM pg_proc p " +
                            "JOIN pg_namespace n ON n.oid = p.pronamespace " +
                            "WHERE n.nspname = ? AND p.proname = ? " +
                            "LIMIT 1")) {
                ps.setString(1, schema);
                ps.setString(2, procedureName);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String ddl = rs.getString("ddl");
                        if (ddl != null && !ddl.trim().isEmpty()) {
                            return ddl;
                        }
                    }
                }
            } catch (SQLException ignored) {
                // fallback below
            }

            // 兜底：尝试 information_schema.routines（可能只返回例程体，不保证是完整 DDL）
            StringBuilder ddl = new StringBuilder();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT ROUTINE_DEFINITION FROM INFORMATION_SCHEMA.ROUTINES WHERE ROUTINE_SCHEMA = ? AND ROUTINE_NAME = ?")) {
                ps.setString(1, schema);
                ps.setString(2, procedureName);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        ddl.append(rs.getString(1));
                    }
                }
            } catch (SQLException ignored) { }

            if (ddl.length() == 0) {
                return "-- 存储过程/函数不存在或无法获取定义";
            }
            return "-- 仅获取到例程体（非完整DDL），可尝试从 pg_proc/pg_get_functiondef 获取更完整定义\n" + ddl;
        }

        // @AI-Begin T9rKd 20261019 DSH
        // 达梦/Oracle：优先 DBMS_METADATA.GET_DDL（用户实测可用）；达梦部分版本 ALL_SOURCE 取不到源码，
        // 且 schema 为空时 OWNER = NULL 恒不命中，故 ALL_SOURCE 仅作兜底且不再强依赖 schema
        if (dbType == DatabaseType.ORACLE || dbType == DatabaseType.DM) {
            String metadataDdl = getProcedureDdlFromDbmsMetadata(conn, dbType, schema, procedureName);
            if (metadataDdl != null && !metadataDdl.trim().isEmpty()) {
                return metadataDdl.trim();
            }
            return getProcedureDdlFromAllSource(conn, schema, procedureName);
        }

        if (dbType != DatabaseType.MYSQL) {
            return "-- 不支持的数据库类型";
        }

        StringBuilder ddl = new StringBuilder();
        String sql = "SELECT ROUTINE_DEFINITION FROM INFORMATION_SCHEMA.ROUTINES "
                + "WHERE ROUTINE_SCHEMA = ? AND ROUTINE_NAME = ? AND ROUTINE_TYPE = 'PROCEDURE'";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, procedureName);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    ddl.append(rs.getString(1));
                }
            }
        }

        if (ddl.length() == 0) {
            return "-- 存储过程不存在或无法获取存储过程定义";
        }

        return ddl.toString();
        // @AI-End T9rKd 20261019 DSH
    }
    
    // @AI-Begin T9rKc 20261019 DSH
    /**
     * 通过 DBMS_METADATA.GET_DDL 获取存储过程/函数定义（Oracle/达梦）。
     * schema 为空时使用两参数版本，按当前会话 schema 解析（与用户在客户端手工执行的
     * SELECT dbms_metadata.get_ddl('PROCEDURE', 'PRO_BDG002') FROM dual 一致）；
     * 达梦不设置 transform 参数，任何异常返回 null 交由上层回退 ALL_SOURCE。
     */
    private String getProcedureDdlFromDbmsMetadata(Connection conn, DatabaseType dbType, String schema, String procedureName) {
        if (dbType == DatabaseType.ORACLE) {
            try (Statement stmt = conn.createStatement()) {
                stmt.execute("BEGIN DBMS_METADATA.SET_TRANSFORM_PARAM(DBMS_METADATA.SESSION_TRANSFORM, 'SQLTERMINATOR', TRUE); END;");
                stmt.execute("BEGIN DBMS_METADATA.SET_TRANSFORM_PARAM(DBMS_METADATA.SESSION_TRANSFORM, 'PRETTY', TRUE); END;");
            } catch (SQLException ignored) {
                // 转换参数设置失败不影响 GET_DDL 本身
            }
        }
        boolean withSchema = schema != null && !schema.trim().isEmpty();
        // 达梦/Oracle 的函数与存储过程同为“例程”，对象类型不可确定，先 PROCEDURE 再 FUNCTION
        for (String objectType : new String[]{"PROCEDURE", "FUNCTION"}) {
            String ddlSql = withSchema
                    ? "SELECT DBMS_METADATA.GET_DDL('" + objectType + "', ?, ?) AS DDL FROM DUAL"
                    : "SELECT DBMS_METADATA.GET_DDL('" + objectType + "', ?) AS DDL FROM DUAL";
            try (PreparedStatement ps = conn.prepareStatement(ddlSql)) {
                ps.setString(1, procedureName);
                if (withSchema) {
                    ps.setString(2, schema);
                }
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String ddl = rs.getString("DDL");
                        if (ddl != null && !ddl.trim().isEmpty()) {
                            return ddl;
                        }
                    }
                }
            } catch (SQLException e) {
                log.debug("DBMS_METADATA.GET_DDL('{}', {}) 未取到定义: {}", objectType, procedureName, e.getMessage());
            }
        }
        return null;
    }

    /**
     * 兜底：从 ALL_SOURCE 拼接存储过程源码。schema 为空时不加 OWNER 过滤（避免 OWNER = NULL 恒不命中），
     * 名称与类型统一用 UPPER 比较，兼容大小写与函数对象。
     */
    private String getProcedureDdlFromAllSource(Connection conn, String schema, String procedureName) {
        boolean withOwner = schema != null && !schema.trim().isEmpty();
        String sql = withOwner
                ? "SELECT TEXT FROM ALL_SOURCE WHERE UPPER(OWNER) = UPPER(?) AND UPPER(NAME) = UPPER(?) "
                        + "AND UPPER(TYPE) IN ('PROCEDURE', 'FUNCTION') ORDER BY LINE"
                : "SELECT TEXT FROM ALL_SOURCE WHERE UPPER(NAME) = UPPER(?) "
                        + "AND UPPER(TYPE) IN ('PROCEDURE', 'FUNCTION') ORDER BY LINE";
        StringBuilder ddl = new StringBuilder();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            int index = 1;
            if (withOwner) {
                ps.setString(index++, schema);
            }
            ps.setString(index, procedureName);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ddl.append(rs.getString("TEXT"));
                }
            }
        } catch (SQLException e) {
            log.warn("从ALL_SOURCE获取存储过程定义失败: {}", e.getMessage());
        }
        if (ddl.length() == 0) {
            return "-- 存储过程不存在或无法获取存储过程定义";
        }
        return ddl.toString();
    }
    // @AI-End T9rKc 20261019 DSH

    private String generateTriggerDdl(Connection conn, DatabaseType dbType, String schema, String triggerName) throws SQLException {
        // GaussDB：优先使用 pg_get_triggerdef 获取完整 CREATE TRIGGER 语句
        // @AI-Begin P6tDl 20260721 Claude
        if (dbType == DatabaseType.GAUSSDB || dbType == DatabaseType.POSTGRESQL) {
        // @AI-End P6tDl 20260721 Claude
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT pg_get_triggerdef(t.oid, true) AS ddl " +
                            "FROM pg_trigger t " +
                            "JOIN pg_class c ON c.oid = t.tgrelid " +
                            "JOIN pg_namespace n ON n.oid = c.relnamespace " +
                            "WHERE NOT t.tgisinternal AND n.nspname = ? AND t.tgname = ? " +
                            "LIMIT 1")) {
                ps.setString(1, schema);
                ps.setString(2, triggerName);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String ddl = rs.getString("ddl");
                        if (ddl != null && !ddl.trim().isEmpty()) {
                            String trimmed = ddl.trim();
                            return trimmed.endsWith(";") ? trimmed : (trimmed + ";");
                        }
                    }
                }
            } catch (SQLException ignored) {
                // fallback below
            }

            // 兜底：尝试 information_schema.triggers（通常只能拿到 action_statement，不是完整 DDL）
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT ACTION_STATEMENT FROM INFORMATION_SCHEMA.TRIGGERS WHERE TRIGGER_SCHEMA = ? AND TRIGGER_NAME = ?")) {
                ps.setString(1, schema);
                ps.setString(2, triggerName);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String action = rs.getString(1);
                        if (action != null && !action.trim().isEmpty()) {
                            return "-- 仅获取到触发器 action_statement（非完整DDL），可尝试从 pg_trigger/pg_get_triggerdef 获取更完整定义\n" + action;
                        }
                    }
                }
            } catch (SQLException ignored) { }
            return "-- 触发器不存在或无法获取触发器定义";
        }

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
    
    private String generateSequenceDdl(Connection conn, DatabaseType dbType, String schema, String sequenceName) throws SQLException {
        if (dbType == DatabaseType.MYSQL) {
            return "-- MySQL不支持序列";
        }
        
        String sql;
        if (dbType == DatabaseType.ORACLE) {
            sql = "SELECT MIN_VALUE, MAX_VALUE, INCREMENT_BY, CYCLE_FLAG, ORDER_FLAG, CACHE_SIZE, LAST_NUMBER " +
                  "FROM ALL_SEQUENCES WHERE SEQUENCE_OWNER = ? AND SEQUENCE_NAME = ?";
        } else if (dbType == DatabaseType.DM) {
            sql = "SELECT MIN_VALUE, MAX_VALUE, INCREMENT_BY, CYCLE_FLAG, ORDER_FLAG, CACHE_SIZE, LAST_NUMBER " +
                  "FROM DBA_SEQUENCES WHERE SEQUENCE_OWNER = ? AND SEQUENCE_NAME = ?";
        // @AI-Begin P7sSq 20260721 Claude
        } else if (dbType == DatabaseType.GAUSSDB || dbType == DatabaseType.POSTGRESQL) {
        // @AI-End P7sSq 20260721 Claude
            sql = "SELECT min_value, max_value, increment, cycle, cache_size, last_value " +
                  "FROM information_schema.sequences WHERE sequence_schema = ? AND sequence_name = ?";
        } else {
            return "-- 不支持的数据库类型";
        }
        
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, sequenceName);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    StringBuilder ddl = new StringBuilder();
                    ddl.append("CREATE SEQUENCE ");
                    if (schema != null && !schema.isEmpty()) {
                        ddl.append(quoteIdentifier(dbType, schema)).append(".");
                    }
                    ddl.append(quoteIdentifier(dbType, sequenceName));
                    
                    // @AI-Begin P8sMp 20260721 Claude
                    if (dbType == DatabaseType.GAUSSDB || dbType == DatabaseType.POSTGRESQL) {
                    // @AI-End P8sMp 20260721 Claude
                        BigDecimal minValue = rs.getBigDecimal("min_value");
                        BigDecimal maxValue = rs.getBigDecimal("max_value");
                        BigDecimal increment = rs.getBigDecimal("increment");
                        String cycle = rs.getString("cycle");
                        BigDecimal cacheSize = rs.getBigDecimal("cache_size");
                        BigDecimal lastValue = rs.getBigDecimal("last_value");
                        
                        if (minValue != null) {
                            ddl.append("\n  MINVALUE ").append(minValue);
                        }
                        if (maxValue != null) {
                            ddl.append("\n  MAXVALUE ").append(maxValue);
                        }
                        if (increment != null) {
                            ddl.append("\n  INCREMENT BY ").append(increment);
                        }
                        if ("YES".equalsIgnoreCase(cycle)) {
                            ddl.append("\n  CYCLE");
                        } else {
                            ddl.append("\n  NO CYCLE");
                        }
                        if (cacheSize != null && cacheSize.intValue() > 0) {
                            ddl.append("\n  CACHE ").append(cacheSize);
                        } else {
                            ddl.append("\n  NO CACHE");
                        }
                        if (lastValue != null) {
                            ddl.append("\n  START WITH ").append(lastValue);
                        }
                    } else {
                        BigDecimal minValue = rs.getBigDecimal("MIN_VALUE");
                        BigDecimal maxValue = rs.getBigDecimal("MAX_VALUE");
                        BigDecimal incrementBy = rs.getBigDecimal("INCREMENT_BY");
                        String cycleFlag = rs.getString("CYCLE_FLAG");
                        String orderFlag = rs.getString("ORDER_FLAG");
                        BigDecimal cacheSize = rs.getBigDecimal("CACHE_SIZE");
                        BigDecimal lastNumber = rs.getBigDecimal("LAST_NUMBER");
                        
                        if (minValue != null) {
                            ddl.append("\n  MINVALUE ").append(minValue);
                        }
                        if (maxValue != null) {
                            ddl.append("\n  MAXVALUE ").append(maxValue);
                        }
                        if (incrementBy != null) {
                            ddl.append("\n  INCREMENT BY ").append(incrementBy);
                        }
                        if ("Y".equalsIgnoreCase(cycleFlag)) {
                            ddl.append("\n  CYCLE");
                        } else {
                            ddl.append("\n  NOCYCLE");
                        }
                        if ("Y".equalsIgnoreCase(orderFlag)) {
                            ddl.append("\n  ORDER");
                        } else {
                            ddl.append("\n  NOORDER");
                        }
                        if (cacheSize != null && cacheSize.intValue() > 0) {
                            ddl.append("\n  CACHE ").append(cacheSize);
                        } else {
                            ddl.append("\n  NOCACHE");
                        }
                        if (lastNumber != null) {
                            ddl.append("\n  START WITH ").append(lastNumber);
                        }
                    }
                    
                    ddl.append(";");
                    return ddl.toString();
                }
            }
        }
        return "-- 序列不存在或无法获取序列定义";
    }
    
    private String quoteIdentifier(DatabaseType dbType, String identifier) {
        if (identifier == null) return "";
        
        switch (dbType) {
            case MYSQL:
                return "`" + identifier + "`";
            case ORACLE:
            case DM:
            case GAUSSDB:
            // @AI-Begin P9qId 20260721 Claude
            case POSTGRESQL:
            // @AI-End P9qId 20260721 Claude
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
        // @AI-Begin Nb9Wu 20261009 Claude Code
        // 该 DTO 用于建立物理连接：必须带上 Oracle 连接方式与登录身份，
        // 否则 SERVICE_NAME 会被兜底成 SID，SYSDBA/SYSOPER 会退化为普通登录。
        dto.setConnectType(config.getConnectType());
        dto.setOracleLoginRole(config.getOracleLoginRole());
        // @AI-End Nb9Wu 20261009 Claude Code
        return dto;
    }
    
    /**
     * 提取连接错误信息，提供更友好的错误提示
     */
    private String extractConnectionErrorMessage(SQLException e) {
        String message = e.getMessage();
        Throwable cause = e.getCause();
        
        // 检查底层异常
        if (cause != null) {
            String causeMessage = cause.getMessage();
            if (causeMessage != null) {
                // Oracle特定的网络错误
                if (causeMessage.contains("Got minus one from a read call")) {
                    if (causeMessage.contains("connect lapse")) {
                        return "网络连接错误: 无法连接到数据库服务器。可能原因：\n" +
                               "1. 主机地址或端口不正确\n" +
                               "2. 数据库服务未启动\n" +
                               "3. 防火墙阻止连接\n" +
                               "4. 网络延迟或超时\n" +
                               "5. SID或服务名配置错误";
                    }
                    return "网络连接错误: 无法连接到数据库服务器，请检查主机地址、端口和网络连接";
                }
                if (causeMessage.contains("Connection refused") || causeMessage.contains("connect lapse")) {
                    return "连接被拒绝: 无法连接到数据库服务器，请检查主机地址和端口";
                }
            }
        }
        
        if (message != null && !message.trim().isEmpty()) {
            if (message.contains("IO 错误") && message.contains("Got minus one from a read call")) {
                if (message.contains("connect lapse")) {
                    return "网络连接错误: 无法连接到数据库服务器。请检查连接参数和网络连接";
                }
                return "网络连接错误: 无法连接到数据库服务器，请检查主机地址、端口和网络连接";
            } else if (message.contains("Got minus one from a read call")) {
                return "网络连接错误: 无法连接到数据库服务器，请检查主机地址、端口和网络连接";
            } else if (message.contains("ORA-")) {
                return "Oracle数据库错误: " + message;
            } else if (message.contains("timeout") || message.contains("timed out")) {
                return "连接超时: 无法在指定时间内连接到数据库服务器";
            }
            return message;
        }
        return "数据库连接失败: " + e.getClass().getSimpleName();
    }
    
    @Override
    public void exportTablesToExcelStream(Long connectionId, List<TableExportInfo> tables,
                                          OutputStream outputStream, ProgressCallback progressCallback) {
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        
        if (dbType == DatabaseType.REDIS) {
            throw new RuntimeException("Redis数据库不支持表结构导出");
        }
        
        // 使用SXSSFWorkbook进行流式写入，避免内存溢出
        // 在内存中只保留100行，超过的行会写入临时文件
        try (SXSSFWorkbook workbook = new SXSSFWorkbook(100)) {
            int total = tables.size();
            int current = 0;
            
            for (TableExportInfo tableInfo : tables) {
                current++;
                String schema = tableInfo.getSchema();
                String tableName = tableInfo.getTableName();
                
                try {
                    // 获取表结构
                    Map<String, Object> structure = getTableStructure(connectionId, schema, tableName);
                    
                    // 创建sheet，sheet名称使用表名（Excel sheet名称限制31个字符）
                    String sheetName = tableName.length() > 31 ? tableName.substring(0, 31) : tableName;
                    Sheet sheet = workbook.createSheet(sheetName);
                    
                    // 创建样式
                    CellStyle headerStyle = workbook.createCellStyle();
                    Font headerFont = workbook.createFont();
                    headerFont.setBold(true);
                    headerStyle.setFont(headerFont);
                    headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
                    headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
                    headerStyle.setAlignment(HorizontalAlignment.CENTER);
                    headerStyle.setVerticalAlignment(VerticalAlignment.CENTER);
                    headerStyle.setBorderBottom(BorderStyle.THIN);
                    headerStyle.setBorderTop(BorderStyle.THIN);
                    headerStyle.setBorderLeft(BorderStyle.THIN);
                    headerStyle.setBorderRight(BorderStyle.THIN);
                    
                    CellStyle dataStyle = workbook.createCellStyle();
                    dataStyle.setBorderBottom(BorderStyle.THIN);
                    dataStyle.setBorderTop(BorderStyle.THIN);
                    dataStyle.setBorderLeft(BorderStyle.THIN);
                    dataStyle.setBorderRight(BorderStyle.THIN);
                    dataStyle.setVerticalAlignment(VerticalAlignment.CENTER);
                    
                    // 创建表头
                    Row headerRow = sheet.createRow(0);
                    String[] headers = {"编号", "名称", "数据类型", "字段中文", "是否必填", "说明", "是否部标"};
                    for (int i = 0; i < headers.length; i++) {
                        Cell cell = headerRow.createCell(i);
                        cell.setCellValue(headers[i]);
                        cell.setCellStyle(headerStyle);
                    }
                    
                    // 获取列信息
                    @SuppressWarnings("unchecked")
                    List<Map<String, Object>> columns = (List<Map<String, Object>>) structure.get("columns");
                    
                    if (columns != null && !columns.isEmpty()) {
                        int rowNum = 1;
                        int colNum = 1; // 编号从1开始
                        
                        for (Map<String, Object> column : columns) {
                            Row row = sheet.createRow(rowNum);
                            
                            // 编号
                            Cell cell0 = row.createCell(0);
                            cell0.setCellValue(colNum);
                            cell0.setCellStyle(dataStyle);
                            
                            // 名称（字段名）
                            Cell cell1 = row.createCell(1);
                            String columnName = (String) column.get("columnName");
                            cell1.setCellValue(columnName != null ? columnName : "");
                            cell1.setCellStyle(dataStyle);
                            
                            // 数据类型（typeName + columnSize）
                            Cell cell2 = row.createCell(2);
                            String typeName = (String) column.get("typeName");
                            Integer columnSize = (Integer) column.get("columnSize");
                            String dataType = formatDataType(typeName, columnSize);
                            cell2.setCellValue(dataType);
                            cell2.setCellStyle(dataStyle);
                            
                            // 字段中文（remarks/备注）
                            Cell cell3 = row.createCell(3);
                            String remarks = (String) column.get("remarks");
                            cell3.setCellValue(remarks != null ? remarks : "");
                            cell3.setCellStyle(dataStyle);
                            
                            // 是否必填（nullable: 0=必填/否，1=可空/是，所以显示为：nullable===0 ? '是' : '否'）
                            Cell cell4 = row.createCell(4);
                            Integer nullable = (Integer) column.get("nullable");
                            String required = (nullable != null && nullable == 0) ? "是" : "否";
                            cell4.setCellValue(required);
                            cell4.setCellStyle(dataStyle);
                            
                            // 说明（remarks，如果为空则使用columnDef）
                            Cell cell5 = row.createCell(5);
                            String description = remarks;
                            if (description == null || description.trim().isEmpty()) {
                                description = (String) column.get("columnDef");
                            }
                            cell5.setCellValue(description != null ? description : "");
                            cell5.setCellStyle(dataStyle);
                            
                            // 是否部标（留空）
                            Cell cell6 = row.createCell(6);
                            cell6.setCellValue("");
                            cell6.setCellStyle(dataStyle);
                            
                            rowNum++;
                            colNum++;
                        }
                        
                        // 设置列宽
                        sheet.setColumnWidth(0, 2000);  // 编号
                        sheet.setColumnWidth(1, 4000);  // 名称
                        sheet.setColumnWidth(2, 5000);  // 数据类型
                        sheet.setColumnWidth(3, 4000);  // 字段中文
                        sheet.setColumnWidth(4, 3000);  // 是否必填
                        sheet.setColumnWidth(5, 6000);  // 说明
                        sheet.setColumnWidth(6, 3000);  // 是否部标
                    }
                    
                    // 推送进度
                    if (progressCallback != null) {
                        progressCallback.onProgress(current, total, tableName);
                    }
                    
                } catch (Exception e) {
                    log.error("导出表 {} 结构失败", tableName, e);
                    // 即使某个表失败，也继续处理其他表
                    if (progressCallback != null) {
                        progressCallback.onProgress(current, total, tableName + " (失败: " + e.getMessage() + ")");
                    }
                }
            }
            
            // 写入输出流
            workbook.write(outputStream);
            workbook.dispose(); // 清理临时文件
            
        } catch (Exception e) {
            log.error("导出表结构到Excel失败", e);
            throw new RuntimeException("导出表结构到Excel失败: " + e.getMessage());
        }
    }
    
    /**
     * 格式化数据类型字符串
     */
    private String formatDataType(String typeName, Integer columnSize) {
        if (typeName == null) {
            return "";
        }
        
        // 如果columnSize有效且大于0，添加到类型名称后面
        if (columnSize != null && columnSize > 0) {
            return typeName + "(" + columnSize + ")";
        }
        
        return typeName;
    }
    
    /**
     * 通过 SQL 查询主键（Oracle/DM 等 DatabaseMetaData.getPrimaryKeys 可能返回空时的备选方案）
     */
    private List<String> getPrimaryKeysBySql(Connection conn, DatabaseType dbType,
            String schema, String tableName) throws SQLException {
        List<String> primaryKeys = new ArrayList<>();
        if (schema == null || tableName == null) {
            return primaryKeys;
        }

        String sql;
        if (dbType == DatabaseType.ORACLE || dbType == DatabaseType.DM) {
            sql = "SELECT cols.COLUMN_NAME " +
                  "FROM ALL_CONSTRAINTS cons " +
                  "INNER JOIN ALL_CONS_COLUMNS cols " +
                  "ON cons.OWNER = cols.OWNER AND cons.CONSTRAINT_NAME = cols.CONSTRAINT_NAME " +
                  "WHERE cons.CONSTRAINT_TYPE = 'P' " +
                  "AND cons.OWNER = ? AND cons.TABLE_NAME = ? " +
                  "ORDER BY cols.POSITION";
        } else {
            return primaryKeys;
        }

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, schema);
            ps.setString(2, tableName);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    primaryKeys.add(rs.getString("COLUMN_NAME"));
                }
            }
        }
        return primaryKeys;
    }

    /**
     * 通过SQL直接查询字段信息（作为DatabaseMetaData的备选方案）
     */
    private List<Map<String, Object>> getColumnsBySql(Connection conn, DatabaseType dbType, 
            String schema, String tableName) throws SQLException {
        List<Map<String, Object>> columns = new ArrayList<>();
        
        log.debug("getColumnsBySql: dbType={}, schema={}, tableName={}", dbType, schema, tableName);
        
        try {
            String sql;
            if (dbType == DatabaseType.ORACLE || dbType == DatabaseType.DM) {
                // Oracle/达梦：从 ALL_TAB_COLUMNS 获取字段信息
                sql = "SELECT COLUMN_NAME, DATA_TYPE, DATA_LENGTH, DATA_PRECISION, DATA_SCALE, " +
                      "NULLABLE, DATA_DEFAULT " +
                      "FROM ALL_TAB_COLUMNS " +
                      "WHERE OWNER = ? AND TABLE_NAME = ? " +
                      "ORDER BY COLUMN_ID";
                log.debug("执行SQL查询: {}", sql);
            } else if (dbType == DatabaseType.MYSQL) {
                // MySQL：从 INFORMATION_SCHEMA.COLUMNS 获取字段信息
                sql = "SELECT COLUMN_NAME, DATA_TYPE, CHARACTER_MAXIMUM_LENGTH AS COLUMN_SIZE, " +
                      "NUMERIC_PRECISION, NUMERIC_SCALE, IS_NULLABLE, COLUMN_DEFAULT, COLUMN_COMMENT AS REMARKS " +
                      "FROM INFORMATION_SCHEMA.COLUMNS " +
                      "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? " +
                      "ORDER BY ORDINAL_POSITION";
            // @AI-Begin P0gCs 20260721 Claude
            } else if (dbType == DatabaseType.GAUSSDB || dbType == DatabaseType.POSTGRESQL) {
            // @AI-End P0gCs 20260721 Claude
                // GaussDB：从 INFORMATION_SCHEMA.COLUMNS 获取字段信息
                sql = "SELECT COLUMN_NAME, DATA_TYPE, CHARACTER_MAXIMUM_LENGTH AS COLUMN_SIZE, " +
                      "NUMERIC_PRECISION, NUMERIC_SCALE, IS_NULLABLE, COLUMN_DEFAULT " +
                      "FROM INFORMATION_SCHEMA.COLUMNS " +
                      "WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ? " +
                      "ORDER BY ORDINAL_POSITION";
            } else {
                return columns; // 不支持的数据库类型
            }
            
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, schema);
                ps.setString(2, tableName);
                log.debug("SQL参数: schema={}, tableName={}", schema, tableName);
                try (ResultSet rs = ps.executeQuery()) {
                    int count = 0;
                    while (rs.next()) {
                        count++;
                        Map<String, Object> column = new HashMap<>();
                        column.put("columnName", rs.getString("COLUMN_NAME"));
                        column.put("typeName", rs.getString("DATA_TYPE"));
                        
                        // 处理列大小
                        Object columnSize = rs.getObject("COLUMN_SIZE");
                        if (columnSize == null) {
                            columnSize = rs.getObject("DATA_LENGTH");
                        }
                        if (columnSize != null) {
                            column.put("columnSize", columnSize instanceof Number ? 
                                ((Number) columnSize).intValue() : Integer.parseInt(columnSize.toString()));
                        }
                        
                        // 处理精度和小数位数
                        Object precision = rs.getObject("DATA_PRECISION");
                        if (precision != null) {
                            column.put("decimalDigits", precision instanceof Number ? 
                                ((Number) precision).intValue() : Integer.parseInt(precision.toString()));
                        } else {
                            Object scale = rs.getObject("DATA_SCALE");
                            if (scale != null) {
                                column.put("decimalDigits", scale instanceof Number ? 
                                    ((Number) scale).intValue() : Integer.parseInt(scale.toString()));
                            }
                        }
                        
                        // 处理可空性
                        String nullable = rs.getString("IS_NULLABLE");
                        if (nullable != null) {
                            column.put("nullable", "YES".equalsIgnoreCase(nullable) ? 1 : 0);
                        } else {
                            String nullableStr = rs.getString("NULLABLE");
                            if (nullableStr != null) {
                                column.put("nullable", "Y".equalsIgnoreCase(nullableStr) ? 1 : 0);
                            }
                        }
                        
                        // 处理默认值
                        String columnDef = rs.getString("DATA_DEFAULT");
                        if (columnDef == null) {
                            columnDef = rs.getString("COLUMN_DEFAULT");
                        }
                        column.put("columnDef", columnDef);
                        
                        // 处理备注
                        String remarks = rs.getString("REMARKS");
                        if (remarks == null) {
                            remarks = rs.getString("COLUMN_COMMENT");
                        }
                        column.put("remarks", remarks);
                        
                        columns.add(column);
                    }
                    log.debug("SQL查询返回 {} 行数据", count);
                }
            }
            
            log.info("通过SQL查询获取到 {} 个字段: tableName={}, schema={}", 
                columns.size(), tableName, schema);
        } catch (SQLException e) {
            log.error("通过SQL查询字段信息失败: tableName={}, schema={}, error={}", 
                tableName, schema, e.getMessage(), e);
        }
        
        return columns;
    }
    
    @Override
    public void updateTableStructure(Long connectionId, String schema, com.database.dto.UpdateTableStructureRequest request) {
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        String schemaPattern = schema != null ? schema : config.getSchema();
        
        try {
            Connection conn = connectionManager.getConnection(connectionId, 
                convertToDTO(config), dbType);
            conn.setAutoCommit(false);
            
            try {
                String tableName = request.getOriginalTableName();
                String newTableName = request.getNewTableName();
                
                // 1. 修改表名（如果需要）
                if (newTableName != null && !newTableName.trim().isEmpty() 
                    && !newTableName.equals(tableName)) {
                    String renameSql = generateRenameTableSql(dbType, schemaPattern, tableName, newTableName);
                    try (Statement stmt = conn.createStatement()) {
                        stmt.execute(renameSql);
                        log.info("表名已修改: {} -> {}", tableName, newTableName);
                        tableName = newTableName; // 更新当前表名
                    }
                }
                
                // 2. 获取原始列信息（用于比较）
                Map<String, Object> originalStructure = getTableStructure(connectionId, schema, tableName);
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> originalColumns = (List<Map<String, Object>>) originalStructure.get("columns");
                Map<String, Map<String, Object>> originalColumnMap = new HashMap<>();
                for (Map<String, Object> col : originalColumns) {
                    originalColumnMap.put((String) col.get("columnName"), col);
                }
                
                // 3. 处理列的修改、添加和删除
                for (com.database.dto.UpdateTableStructureRequest.ColumnInfo newColumn : request.getColumns()) {
                    String columnName = newColumn.getColumnName();
                    String originalColumnName = newColumn.getOriginalColumnName();
                    
                    // 检查是否标记为删除
                    if (Boolean.TRUE.equals(newColumn.getIsDeleted())) {
                        // 删除列
                        String dropSql = generateDropColumnSql(dbType, schemaPattern, tableName, columnName);
                        try (Statement stmt = conn.createStatement()) {
                            stmt.execute(dropSql);
                            log.info("列已删除: {}.{}", tableName, columnName);
                        }
                        continue;
                    }
                    
                    // 检查是否为新列
                    if (Boolean.TRUE.equals(newColumn.getIsNew())) {
                        // 添加新列
                        String addSql = generateAddColumnSql(dbType, schemaPattern, tableName, newColumn);
                        try (Statement stmt = conn.createStatement()) {
                            stmt.execute(addSql);
                            log.info("列已添加: {}.{}", tableName, columnName);
                        }
                    } else {
                        // 修改现有列
                        Map<String, Object> originalColumn = originalColumnMap.get(
                            originalColumnName != null ? originalColumnName : columnName);
                        
                        if (originalColumn != null) {
                            // 检查列名是否改变
                            if (originalColumnName != null && !originalColumnName.equals(columnName)) {
                                // 重命名列
                                String renameSql = generateRenameColumnSql(dbType, schemaPattern, 
                                    tableName, originalColumnName, columnName, newColumn);
                                try (Statement stmt = conn.createStatement()) {
                                    stmt.execute(renameSql);
                                    log.info("列名已修改: {} -> {}", originalColumnName, columnName);
                                }
                            }
                            
                            // 检查列属性是否改变
                            if (hasColumnChanged(originalColumn, newColumn)) {
                                String modifySql = generateModifyColumnSql(dbType, schemaPattern, tableName, newColumn);
                                try (Statement stmt = conn.createStatement()) {
                                    stmt.execute(modifySql);
                                    log.info("列属性已修改: {}.{}", tableName, columnName);
                                }
                            }
                        }
                    }
                    
                    // 更新列备注（如果支持）
                    if (newColumn.getRemarks() != null) {
                        String commentSql = generateColumnCommentSql(dbType, schemaPattern, tableName, 
                            columnName, newColumn.getRemarks(), newColumn);
                        if (commentSql != null) {
                            try (Statement stmt = conn.createStatement()) {
                                stmt.execute(commentSql);
                                log.info("列备注已更新: {}.{}", tableName, columnName);
                            } catch (SQLException e) {
                                log.warn("更新列备注失败: {}", e.getMessage());
                            }
                        }
                    }
                }
                
                // 4. 处理主键修改
                @SuppressWarnings("unchecked")
                List<String> originalPrimaryKeys = (List<String>) originalStructure.get("primaryKeys");
                List<String> newPrimaryKeys = request.getPrimaryKeys() != null ? request.getPrimaryKeys() : new ArrayList<>();
                
                if (!originalPrimaryKeys.equals(newPrimaryKeys)) {
                    // 先删除原主键
                    if (!originalPrimaryKeys.isEmpty()) {
                        String dropPkSql = generateDropPrimaryKeySql(dbType, schemaPattern, tableName);
                        try (Statement stmt = conn.createStatement()) {
                            stmt.execute(dropPkSql);
                            log.info("原主键已删除: {}", tableName);
                        }
                    }
                    
                    // 添加新主键
                    if (!newPrimaryKeys.isEmpty()) {
                        String addPkSql = generateAddPrimaryKeySql(dbType, schemaPattern, tableName, newPrimaryKeys);
                        try (Statement stmt = conn.createStatement()) {
                            stmt.execute(addPkSql);
                            log.info("新主键已添加: {}", tableName);
                        }
                    }
                }
                
                conn.commit();
                log.info("表结构更新成功: connectionId={}, schema={}, tableName={}", 
                    connectionId, schemaPattern, tableName);
                    
            } catch (SQLException e) {
                conn.rollback();
                throw new RuntimeException("更新表结构失败: " + e.getMessage(), e);
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (SQLException e) {
            log.error("更新表结构失败", e);
            throw new RuntimeException("更新表结构失败: " + e.getMessage());
        }
    }
    
    private String generateRenameTableSql(DatabaseType dbType, String schema, String oldName, String newName) {
        String schemaPrefix = schema != null && !schema.trim().isEmpty() 
            ? quoteIdentifier(dbType, schema) + "." : "";
        switch (dbType) {
            case ORACLE:
            case DM:
                return String.format("ALTER TABLE %s%s RENAME TO %s", 
                    schemaPrefix, quoteIdentifier(dbType, oldName), quoteIdentifier(dbType, newName));
            case MYSQL:
                return String.format("ALTER TABLE %s%s RENAME TO %s", 
                    schemaPrefix, quoteIdentifier(dbType, oldName), quoteIdentifier(dbType, newName));
            case GAUSSDB:
            // @AI-Begin Q1rTb 20260721 Claude
            case POSTGRESQL:
            // @AI-End Q1rTb 20260721 Claude
                return String.format("ALTER TABLE %s%s RENAME TO %s",
                    schemaPrefix, quoteIdentifier(dbType, oldName), quoteIdentifier(dbType, newName));
            default:
                throw new RuntimeException("不支持的数据库类型: " + dbType);
        }
    }

    private String generateAddColumnSql(DatabaseType dbType, String schema, String tableName, 
            com.database.dto.UpdateTableStructureRequest.ColumnInfo column) {
        String schemaPrefix = schema != null && !schema.trim().isEmpty() 
            ? quoteIdentifier(dbType, schema) + "." : "";
        String columnDef = buildColumnDefinition(dbType, column);
        return String.format("ALTER TABLE %s%s ADD %s %s", 
            schemaPrefix, quoteIdentifier(dbType, tableName), 
            quoteIdentifier(dbType, column.getColumnName()), columnDef);
    }
    
    private String generateModifyColumnSql(DatabaseType dbType, String schema, String tableName, 
            com.database.dto.UpdateTableStructureRequest.ColumnInfo column) {
        String schemaPrefix = schema != null && !schema.trim().isEmpty() 
            ? quoteIdentifier(dbType, schema) + "." : "";
        String columnDef = buildColumnDefinition(dbType, column);
        switch (dbType) {
            case ORACLE:
            case DM:
                return String.format("ALTER TABLE %s%s MODIFY %s %s", 
                    schemaPrefix, quoteIdentifier(dbType, tableName), 
                    quoteIdentifier(dbType, column.getColumnName()), columnDef);
            case MYSQL:
                return String.format("ALTER TABLE %s%s MODIFY COLUMN %s %s", 
                    schemaPrefix, quoteIdentifier(dbType, tableName), 
                    quoteIdentifier(dbType, column.getColumnName()), columnDef);
            case GAUSSDB:
            // @AI-Begin Q2mCo 20260721 Claude
            case POSTGRESQL:
            // @AI-End Q2mCo 20260721 Claude
                return String.format("ALTER TABLE %s%s ALTER COLUMN %s TYPE %s",
                    schemaPrefix, quoteIdentifier(dbType, tableName),
                    quoteIdentifier(dbType, column.getColumnName()), columnDef);
            default:
                throw new RuntimeException("不支持的数据库类型: " + dbType);
        }
    }
    
    private String generateRenameColumnSql(DatabaseType dbType, String schema, String tableName, 
            String oldName, String newName, com.database.dto.UpdateTableStructureRequest.ColumnInfo column) {
        String schemaPrefix = schema != null && !schema.trim().isEmpty() 
            ? quoteIdentifier(dbType, schema) + "." : "";
        switch (dbType) {
            case ORACLE:
            case DM:
                return String.format("ALTER TABLE %s%s RENAME COLUMN %s TO %s", 
                    schemaPrefix, quoteIdentifier(dbType, tableName), 
                    quoteIdentifier(dbType, oldName), quoteIdentifier(dbType, newName));
            case MYSQL:
                // MySQL的CHANGE COLUMN需要完整的列定义
                String columnDef = buildColumnDefinition(dbType, column);
                return String.format("ALTER TABLE %s%s CHANGE COLUMN %s %s %s", 
                    schemaPrefix, quoteIdentifier(dbType, tableName), 
                    quoteIdentifier(dbType, oldName), quoteIdentifier(dbType, newName), columnDef);
            case GAUSSDB:
            // @AI-Begin Q3rCo 20260721 Claude
            case POSTGRESQL:
            // @AI-End Q3rCo 20260721 Claude
                return String.format("ALTER TABLE %s%s RENAME COLUMN %s TO %s",
                    schemaPrefix, quoteIdentifier(dbType, tableName),
                    quoteIdentifier(dbType, oldName), quoteIdentifier(dbType, newName));
            default:
                throw new RuntimeException("不支持的数据库类型: " + dbType);
        }
    }
    
    private String generateDropColumnSql(DatabaseType dbType, String schema, String tableName, String columnName) {
        String schemaPrefix = schema != null && !schema.trim().isEmpty() 
            ? quoteIdentifier(dbType, schema) + "." : "";
        switch (dbType) {
            case ORACLE:
            case DM:
            case GAUSSDB:
            // @AI-Begin Q4dCo 20260721 Claude
            case POSTGRESQL:
            // @AI-End Q4dCo 20260721 Claude
                return String.format("ALTER TABLE %s%s DROP COLUMN %s",
                    schemaPrefix, quoteIdentifier(dbType, tableName), quoteIdentifier(dbType, columnName));
            case MYSQL:
                return String.format("ALTER TABLE %s%s DROP COLUMN %s", 
                    schemaPrefix, quoteIdentifier(dbType, tableName), quoteIdentifier(dbType, columnName));
            default:
                throw new RuntimeException("不支持的数据库类型: " + dbType);
        }
    }
    
    private String generateDropPrimaryKeySql(DatabaseType dbType, String schema, String tableName) {
        String schemaPrefix = schema != null && !schema.trim().isEmpty() 
            ? quoteIdentifier(dbType, schema) + "." : "";
        switch (dbType) {
            case ORACLE:
            case DM:
                return String.format("ALTER TABLE %s%s DROP PRIMARY KEY", 
                    schemaPrefix, quoteIdentifier(dbType, tableName));
            case MYSQL:
                return String.format("ALTER TABLE %s%s DROP PRIMARY KEY", 
                    schemaPrefix, quoteIdentifier(dbType, tableName));
            case GAUSSDB:
            // @AI-Begin Q5dPk 20260721 Claude
            case POSTGRESQL:
            // @AI-End Q5dPk 20260721 Claude
                return String.format("ALTER TABLE %s%s DROP CONSTRAINT %s_pkey",
                    schemaPrefix, quoteIdentifier(dbType, tableName), tableName);
            default:
                throw new RuntimeException("不支持的数据库类型: " + dbType);
        }
    }
    
    private String generateAddPrimaryKeySql(DatabaseType dbType, String schema, String tableName, List<String> primaryKeys) {
        String schemaPrefix = schema != null && !schema.trim().isEmpty() 
            ? quoteIdentifier(dbType, schema) + "." : "";
        StringBuilder pkColumns = new StringBuilder();
        for (int i = 0; i < primaryKeys.size(); i++) {
            if (i > 0) pkColumns.append(", ");
            pkColumns.append(quoteIdentifier(dbType, primaryKeys.get(i)));
        }
        return String.format("ALTER TABLE %s%s ADD PRIMARY KEY (%s)", 
            schemaPrefix, quoteIdentifier(dbType, tableName), pkColumns.toString());
    }
    
    private String generateColumnCommentSql(DatabaseType dbType, String schema, String tableName, 
            String columnName, String comment, com.database.dto.UpdateTableStructureRequest.ColumnInfo column) {
        String schemaPrefix = schema != null && !schema.trim().isEmpty() 
            ? quoteIdentifier(dbType, schema) + "." : "";
        switch (dbType) {
            case ORACLE:
            case DM:
                return String.format("COMMENT ON COLUMN %s%s.%s IS '%s'", 
                    schemaPrefix, quoteIdentifier(dbType, tableName), 
                    quoteIdentifier(dbType, columnName), comment.replace("'", "''"));
            case MYSQL:
                // MySQL需要完整的列定义来更新COMMENT
                String columnDef = buildColumnDefinition(dbType, column);
                return String.format("ALTER TABLE %s%s MODIFY COLUMN %s %s COMMENT '%s'", 
                    schemaPrefix, quoteIdentifier(dbType, tableName), 
                    quoteIdentifier(dbType, columnName), columnDef, comment.replace("'", "''"));
            case GAUSSDB:
            // @AI-Begin Q6cCm 20260721 Claude
            case POSTGRESQL:
            // @AI-End Q6cCm 20260721 Claude
                return String.format("COMMENT ON COLUMN %s%s.%s IS '%s'",
                    schemaPrefix, quoteIdentifier(dbType, tableName),
                    quoteIdentifier(dbType, columnName), comment.replace("'", "''"));
            default:
                return null;
        }
    }
    
    private String buildColumnDefinition(DatabaseType dbType, com.database.dto.UpdateTableStructureRequest.ColumnInfo column) {
        StringBuilder def = new StringBuilder();
        String typeName = column.getTypeName() != null ? column.getTypeName().toUpperCase() : "VARCHAR";
        Integer columnSize = column.getColumnSize();
        Integer decimalDigits = column.getDecimalDigits();
        
        // 构建类型定义
        if (typeName.contains("CHAR") || typeName.contains("VARCHAR") || typeName.contains("TEXT")) {
            if (columnSize != null && columnSize > 0) {
                def.append(typeName).append("(").append(columnSize).append(")");
            } else {
                def.append(typeName);
            }
        } else if (typeName.contains("NUMBER") || typeName.contains("DECIMAL") || typeName.contains("NUMERIC")) {
            if (columnSize != null && columnSize > 0) {
                if (decimalDigits != null && decimalDigits > 0) {
                    def.append(typeName).append("(").append(columnSize).append(",").append(decimalDigits).append(")");
                } else {
                    def.append(typeName).append("(").append(columnSize).append(")");
                }
            } else {
                def.append(typeName);
            }
        } else {
            def.append(typeName);
        }
        
        // 添加可空约束
        if (column.getNullable() != null && column.getNullable() == 0) {
            def.append(" NOT NULL");
        }
        
        // 添加默认值
        if (column.getColumnDef() != null && !column.getColumnDef().trim().isEmpty()) {
            def.append(" DEFAULT ").append(column.getColumnDef());
        }
        
        return def.toString();
    }
    
    private boolean hasColumnChanged(Map<String, Object> original, com.database.dto.UpdateTableStructureRequest.ColumnInfo newColumn) {
        if (!original.get("typeName").equals(newColumn.getTypeName())) return true;
        if (!original.get("columnSize").equals(newColumn.getColumnSize())) return true;
        if (!original.get("decimalDigits").equals(newColumn.getDecimalDigits())) return true;
        if (!original.get("nullable").equals(newColumn.getNullable())) return true;
        String origDef = original.get("columnDef") != null ? original.get("columnDef").toString() : "";
        String newDef = newColumn.getColumnDef() != null ? newColumn.getColumnDef() : "";
        if (!origDef.equals(newDef)) return true;
        return false;
    }
}

