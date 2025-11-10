package com.database.service.impl;

import com.database.common.PageResult;
import com.database.dto.QueryDTO;
import com.database.dto.UpdateDTO;
import com.database.enums.DatabaseType;
import com.database.model.ConnectionConfig;
import com.database.model.QueryHistory;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.QueryHistoryService;
import com.database.service.QueryService;
import com.database.util.ConnectionManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.sql.*;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class QueryServiceImpl implements QueryService {
    
    private final ConnectionConfigRepository repository;
    private final ConnectionManager connectionManager;
    private final QueryHistoryService historyService;
    
    @Override
    public PageResult<Map<String, Object>> executeQuery(QueryDTO dto) {
        ConnectionConfig config = repository.findById(dto.getConnectionId())
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        
        String originalSql = dto.getSql().trim();
        String sqlType = detectSqlType(originalSql);
        
        // 验证：executeQuery 方法只能执行 SELECT 查询
        if (!"SELECT".equals(sqlType)) {
            throw new RuntimeException("执行查询功能只能执行 SELECT 查询，检测到 " + sqlType + " 语句。请使用执行更新功能执行非查询语句。");
        }
        
        long startTime = System.currentTimeMillis();
        QueryHistory history = new QueryHistory();
        history.setConnectionId(dto.getConnectionId());
        history.setConnectionName(config.getName());
        history.setSql(originalSql);
        history.setSqlType(sqlType);
        // 获取当前登录用户名
        String username = getCurrentUsername();
        history.setUsername(username);
        
        try {
            PageResult<Map<String, Object>> result;
            
            if (dbType == DatabaseType.REDIS) {
                result = executeRedisQuery(dto, config);
            } else {
                Connection conn = connectionManager.getConnection(dto.getConnectionId(), 
                    convertToDTO(config), dbType);
                
                String sql = originalSql;
                // 移除末尾的分号，避免在子查询中导致语法错误
                if (sql.endsWith(";")) {
                    sql = sql.substring(0, sql.length() - 1).trim();
                }
                
                // 再次验证（双重保险）
                if (!sql.toLowerCase().trim().startsWith("select")) {
                    throw new RuntimeException("执行查询功能只能执行 SELECT 查询");
                }
                
                result = executeSelectQuery(conn, sql, dto.getCurrent(), dto.getSize());
            }
            
            long executionTime = System.currentTimeMillis() - startTime;
            history.setExecutionStatus("SUCCESS");
            history.setExecutionTimeMs(executionTime);
            if (history.getAffectedRows() == null && result.getTotal() != null) {
                history.setAffectedRows(result.getTotal().intValue());
            }
            historyService.save(history);
            
            return result;
        } catch (Exception e) {
            long executionTime = System.currentTimeMillis() - startTime;
            history.setExecutionStatus("FAILED");
            history.setErrorMessage(e.getMessage());
            history.setExecutionTimeMs(executionTime);
            historyService.save(history);
            
            log.error("执行SQL失败", e);
            throw new RuntimeException("执行SQL失败: " + e.getMessage());
        }
    }
    
    @Override
    public int executeUpdate(QueryDTO dto) {
        ConnectionConfig config = repository.findById(dto.getConnectionId())
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        
        String originalSql = dto.getSql().trim();
        String sqlType = detectSqlType(originalSql);
        long startTime = System.currentTimeMillis();
        QueryHistory history = new QueryHistory();
        history.setConnectionId(dto.getConnectionId());
        history.setConnectionName(config.getName());
        history.setSql(originalSql);
        history.setSqlType(sqlType);
        // 获取当前登录用户名
        String username = getCurrentUsername();
        history.setUsername(username);
        
        try {
            int affectedRows;
            
            // Redis 更新操作也使用 executeRedisQuery 逻辑
            if (dbType == DatabaseType.REDIS) {
                PageResult<Map<String, Object>> result = executeRedisQuery(dto, config);
                // 对于 Redis，返回影响的行数（通常是 1）
                affectedRows = result.getRecords().size() > 0 ? 1 : 0;
            } else {
                Connection conn = connectionManager.getConnection(dto.getConnectionId(), 
                    convertToDTO(config), dbType);
                String sql = originalSql;
                // 移除末尾的分号
                if (sql.endsWith(";")) {
                    sql = sql.substring(0, sql.length() - 1).trim();
                }
                affectedRows = executeUpdate(conn, sql);
            }
            
            long executionTime = System.currentTimeMillis() - startTime;
            history.setExecutionStatus("SUCCESS");
            history.setAffectedRows(affectedRows);
            history.setExecutionTimeMs(executionTime);
            historyService.save(history);
            
            return affectedRows;
        } catch (Exception e) {
            long executionTime = System.currentTimeMillis() - startTime;
            history.setExecutionStatus("FAILED");
            history.setErrorMessage(e.getMessage());
            history.setExecutionTimeMs(executionTime);
            historyService.save(history);
            
            log.error("执行更新失败", e);
            throw new RuntimeException("执行更新失败: " + e.getMessage());
        }
    }
    
    @Override
    public void updateRecord(UpdateDTO dto) {
        ConnectionConfig config = repository.findById(dto.getConnectionId())
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        
        try {
            Connection conn = connectionManager.getConnection(dto.getConnectionId(), 
                convertToDTO(config), dbType);
            
            StringBuilder sql = new StringBuilder("UPDATE ").append(dto.getTableName()).append(" SET ");
            List<Object> params = new ArrayList<>();
            
            boolean first = true;
            for (Map.Entry<String, Object> entry : dto.getData().entrySet()) {
                if (!first) {
                    sql.append(", ");
                }
                sql.append(entry.getKey()).append(" = ?");
                params.add(entry.getValue());
                first = false;
            }
            
            sql.append(" WHERE ");
            first = true;
            for (Map.Entry<String, Object> entry : dto.getWhere().entrySet()) {
                if (!first) {
                    sql.append(" AND ");
                }
                sql.append(entry.getKey()).append(" = ?");
                params.add(entry.getValue());
                first = false;
            }
            
            try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
                for (int i = 0; i < params.size(); i++) {
                    ps.setObject(i + 1, params.get(i));
                }
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            log.error("更新记录失败", e);
            throw new RuntimeException("更新记录失败: " + e.getMessage());
        }
    }
    
    @Override
    public void setAutoCommit(Long connectionId, boolean autoCommit) {
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        
        try {
            Connection conn = connectionManager.getConnection(connectionId, 
                convertToDTO(config), dbType);
            conn.setAutoCommit(autoCommit);
            config.setAutoCommit(autoCommit);
            repository.save(config);
        } catch (SQLException e) {
            log.error("设置自动提交失败", e);
            throw new RuntimeException("设置自动提交失败: " + e.getMessage());
        }
    }
    
    @Override
    public void commit(Long connectionId) {
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        
        try {
            Connection conn = connectionManager.getConnection(connectionId, 
                convertToDTO(config), dbType);
            conn.commit();
        } catch (SQLException e) {
            log.error("提交事务失败", e);
            throw new RuntimeException("提交事务失败: " + e.getMessage());
        }
    }
    
    @Override
    public void rollback(Long connectionId) {
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        
        try {
            Connection conn = connectionManager.getConnection(connectionId, 
                convertToDTO(config), dbType);
            conn.rollback();
        } catch (SQLException e) {
            log.error("回滚事务失败", e);
            throw new RuntimeException("回滚事务失败: " + e.getMessage());
        }
    }
    
    private PageResult<Map<String, Object>> executeSelectQuery(Connection conn, String sql, 
            Integer current, Integer size) throws SQLException {
        // 计算总数
        String countSql = "SELECT COUNT(*) as total FROM (" + sql + ") t";
        long total = 0;
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(countSql)) {
            if (rs.next()) {
                total = rs.getLong("total");
            }
        }
        
        // 分页查询
        String pageSql = buildPageSql(sql, current, size, conn);
        List<Map<String, Object>> records = new ArrayList<>();
        
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(pageSql)) {
            ResultSetMetaData metaData = rs.getMetaData();
            int columnCount = metaData.getColumnCount();
            
            while (rs.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= columnCount; i++) {
                    String columnName = metaData.getColumnLabel(i);
                    Object value = rs.getObject(i);
                    row.put(columnName, value);
                }
                records.add(row);
            }
        }
        
        return new PageResult<>(records, total, current, size);
    }
    
    private int executeUpdate(Connection conn, String sql) throws SQLException {
        try (Statement stmt = conn.createStatement()) {
            return stmt.executeUpdate(sql);
        }
    }
    
    private String buildPageSql(String sql, Integer current, Integer size, Connection conn) throws SQLException {
        String dbProductName = conn.getMetaData().getDatabaseProductName().toLowerCase();
        
        if (dbProductName.contains("mysql")) {
            int offset = (current - 1) * size;
            return sql + " LIMIT " + size + " OFFSET " + offset;
        } else if (dbProductName.contains("oracle")) {
            int start = (current - 1) * size + 1;
            int end = current * size;
            return "SELECT * FROM (SELECT ROWNUM rn, t.* FROM (" + sql + ") t WHERE ROWNUM <= " + end + 
                   ") WHERE rn >= " + start;
        } else if (dbProductName.contains("dm")) {
            int offset = (current - 1) * size;
            return sql + " LIMIT " + size + " OFFSET " + offset;
        } else {
            // 默认使用MySQL分页
            int offset = (current - 1) * size;
            return sql + " LIMIT " + size + " OFFSET " + offset;
        }
    }
    
    private PageResult<Map<String, Object>> executeRedisQuery(QueryDTO dto, ConnectionConfig config) {
        redis.clients.jedis.Jedis jedis = null;
        try {
            com.database.dto.ConnectionDTO connectionDTO = convertToDTO(config);
            // 获取数据库索引，默认为 0
            int databaseIndex = dto.getDatabaseIndex() != null ? dto.getDatabaseIndex() : 0;
            // 确保数据库索引在有效范围内（0-15）
            if (databaseIndex < 0 || databaseIndex > 15) {
                databaseIndex = 0;
            }
            jedis = connectionManager.getJedis(connectionDTO, databaseIndex);
            
            // 执行 Redis 命令（这里假设 SQL 字段包含的是 Redis 命令）
            String[] parts = dto.getSql().trim().split("\\s+");
            
            List<Map<String, Object>> records = new ArrayList<>();
            
            // 简单的 Redis 命令解析和执行
            if (parts.length > 0) {
                String cmd = parts[0].toUpperCase();
                Object result = null;
                
                try {
                    switch (cmd) {
                        case "GET":
                            if (parts.length > 1) {
                                result = jedis.get(parts[1]);
                            }
                            break;
                        case "SET":
                            if (parts.length > 2) {
                                jedis.set(parts[1], parts[2]);
                                result = "OK";
                            }
                            break;
                        case "KEYS":
                            if (parts.length > 1) {
                                result = jedis.keys(parts[1]);
                            } else {
                                result = jedis.keys("*");
                            }
                            break;
                        case "DEL":
                            if (parts.length > 1) {
                                result = jedis.del(parts[1]);
                            }
                            break;
                        case "EXISTS":
                            if (parts.length > 1) {
                                result = jedis.exists(parts[1]);
                            }
                            break;
                        case "TTL":
                            if (parts.length > 1) {
                                result = jedis.ttl(parts[1]);
                            }
                            break;
                        case "TYPE":
                            if (parts.length > 1) {
                                result = jedis.type(parts[1]);
                            }
                            break;
                        case "DBSIZE":
                            result = Long.valueOf(jedis.dbSize());
                            break;
                        case "INFO":
                            result = jedis.info("server");
                            break;
                        case "PING":
                            result = jedis.ping();
                            break;
                        default:
                            // 对于其他命令，尝试使用 eval 或直接执行
                            // 这里简化处理，返回错误信息
                            throw new RuntimeException("不支持的 Redis 命令: " + cmd);
                    }
                } catch (Exception e) {
                    log.error("执行 Redis 命令失败", e);
                    throw new RuntimeException("执行 Redis 命令失败: " + e.getMessage());
                }
                
                // 将结果转换为 Map 格式
                if (result != null) {
                    Map<String, Object> record = new LinkedHashMap<>();
                    if (result instanceof java.util.Set) {
                        // 对于 SET 类型的结果（如 KEYS 命令）
                        @SuppressWarnings("unchecked")
                        java.util.Set<String> keys = (java.util.Set<String>) result;
                        // 将 Set 转换为有序的 List，确保顺序一致
                        java.util.List<String> keysList = new ArrayList<>(keys);
                        // 按 key 名称排序，确保顺序一致
                        Collections.sort(keysList);
                        
                        int index = 0;
                        for (String key : keysList) {
                            // 确保 key 仍然存在（可能在遍历过程中被删除）
                            if (!jedis.exists(key)) {
                                // 如果 key 不存在，跳过或记录
                                continue;
                            }
                            
                            Map<String, Object> row = new LinkedHashMap<>();
                            // 先设置 key，确保 key 和 value 的对应关系
                            row.put("key", key);
                            
                            // 根据 key 的类型获取值
                            String keyType = jedis.type(key);
                            row.put("type", keyType);
                            row.put("ttl", jedis.ttl(key));
                            
                            try {
                                // 再次验证 key 存在，然后获取值
                                if (jedis.exists(key)) {
                                    // 重新获取类型，确保类型是最新的
                                    String currentType = jedis.type(key);
                                    // 如果类型发生变化，使用新的类型
                                    if (!currentType.equals(keyType)) {
                                        keyType = currentType;
                                        row.put("type", keyType);
                                    }
                                    Object value = getRedisValueByType(jedis, key, keyType);
                                    row.put("value", value);
                                } else {
                                    row.put("value", "[KEY NOT EXISTS]");
                                }
                            } catch (Exception e) {
                                // 如果获取值失败，记录错误但不中断
                                log.warn("获取 key {} 的值失败: {}", key, e.getMessage());
                                row.put("value", "获取失败: " + e.getMessage());
                            }
                            
                            records.add(row);
                            index++;
                            // 限制返回数量
                            if (index >= dto.getSize()) {
                                break;
                            }
                        }
                    } else if (result instanceof java.util.List) {
                        // 对于 LIST 类型的结果
                        @SuppressWarnings("unchecked")
                        java.util.List<String> list = (java.util.List<String>) result;
                        int index = 0;
                        for (String item : list) {
                            Map<String, Object> row = new LinkedHashMap<>();
                            row.put("index", index);
                            row.put("value", item);
                            records.add(row);
                            index++;
                            if (index >= dto.getSize()) {
                                break;
                            }
                        }
                    } else {
                        // 对于简单类型的结果
                        record.put("result", result);
                        records.add(record);
                    }
                }
            }
            
            long total = records.size();
            return new PageResult<>(records, total, dto.getCurrent(), dto.getSize());
        } catch (Exception e) {
            log.error("执行 Redis 查询失败", e);
            throw new RuntimeException("执行 Redis 查询失败: " + e.getMessage());
        } finally {
            if (jedis != null) {
                try {
                    jedis.close();
                } catch (Exception e) {
                    log.warn("关闭 Jedis 连接失败", e);
                }
            }
        }
    }
    
    /**
     * 根据 Redis key 的类型获取值
     */
    private Object getRedisValueByType(redis.clients.jedis.Jedis jedis, String key, String type) {
        if (type == null || type.isEmpty()) {
            return null;
        }
        
        switch (type.toUpperCase()) {
            case "STRING":
                return jedis.get(key);
            case "LIST":
                long listLen = jedis.llen(key);
                if (listLen > 0) {
                    // 返回前 10 个元素作为预览
                    java.util.List<String> list = jedis.lrange(key, 0, Math.min(9, listLen - 1));
                    return String.format("[LIST: %d items] %s", listLen, list.toString());
                }
                return "[LIST: empty]";
            case "SET":
                long setSize = jedis.scard(key);
                if (setSize > 0) {
                    // 返回前 10 个元素作为预览
                    java.util.Set<String> set = jedis.smembers(key);
                    java.util.List<String> preview = new ArrayList<>();
                    int count = 0;
                    for (String item : set) {
                        preview.add(item);
                        if (++count >= 10) break;
                    }
                    return String.format("[SET: %d items] %s", setSize, preview.toString());
                }
                return "[SET: empty]";
            case "ZSET":
                long zsetSize = jedis.zcard(key);
                if (zsetSize > 0) {
                    // 返回前 10 个元素作为预览
                    java.util.Set<String> zset = jedis.zrange(key, 0, 9);
                    return String.format("[ZSET: %d items] %s", zsetSize, zset.toString());
                }
                return "[ZSET: empty]";
            case "HASH":
                long hashLen = jedis.hlen(key);
                if (hashLen > 0) {
                    // 返回前 10 个字段作为预览
                    java.util.Map<String, String> hash = jedis.hgetAll(key);
                    java.util.Map<String, String> preview = new LinkedHashMap<>();
                    int count = 0;
                    for (Map.Entry<String, String> entry : hash.entrySet()) {
                        preview.put(entry.getKey(), entry.getValue());
                        if (++count >= 10) break;
                    }
                    return String.format("[HASH: %d fields] %s", hashLen, preview.toString());
                }
                return "[HASH: empty]";
            case "STREAM":
                long streamLen = jedis.xlen(key);
                return String.format("[STREAM: %d entries]", streamLen);
            case "NONE":
                return "[KEY NOT EXISTS]";
            default:
                return String.format("[UNKNOWN TYPE: %s]", type);
        }
    }
    
    private String detectSqlType(String sql) {
        if (sql == null || sql.trim().isEmpty()) {
            return "UNKNOWN";
        }
        String upperSql = sql.trim().toUpperCase();
        if (upperSql.startsWith("SELECT")) {
            return "SELECT";
        } else if (upperSql.startsWith("INSERT")) {
            return "INSERT";
        } else if (upperSql.startsWith("UPDATE")) {
            return "UPDATE";
        } else if (upperSql.startsWith("DELETE")) {
            return "DELETE";
        } else if (upperSql.startsWith("CREATE")) {
            return "CREATE";
        } else if (upperSql.startsWith("DROP")) {
            return "DROP";
        } else if (upperSql.startsWith("ALTER")) {
            return "ALTER";
        } else if (upperSql.startsWith("TRUNCATE")) {
            return "TRUNCATE";
        } else {
            return "OTHER";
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
    
    /**
     * 获取当前登录用户名
     */
    private String getCurrentUsername() {
        try {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication != null && authentication.isAuthenticated()) {
                return authentication.getName();
            }
        } catch (Exception e) {
            log.warn("获取当前用户名失败", e);
        }
        return null;
    }
}

