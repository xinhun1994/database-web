package com.database.service.impl;

import com.database.dto.ConnectionDTO;
import com.database.dto.StatisticsQueryRequest;
import com.database.dto.StatisticsQueryResult;
import com.database.enums.DatabaseType;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.StatisticsQueryRecordService;
import com.database.service.StatisticsQueryService;
import com.database.util.ConnectionManager;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.sql.*;
import java.util.*;
import java.util.concurrent.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class StatisticsQueryServiceImpl implements StatisticsQueryService {
    
    private final ConnectionConfigRepository repository;
    private final ConnectionManager connectionManager;
    private final ObjectMapper objectMapper = new ObjectMapper();
    
    // 使用线程池执行多数据源查询
    private final ExecutorService executorService = Executors.newCachedThreadPool();
    
    @Override
    public void executeQueryStream(
            StatisticsQueryRequest request,
            java.util.function.Consumer<StatisticsQueryResult> onResult,
            java.util.function.Consumer<Throwable> onError,
            Runnable onComplete) {
        
        List<Long> connectionIds = request.getConnectionIds();
        String sql = request.getSql();
        Integer pageSize = request.getPageSize() != null ? request.getPageSize() : 1000;
        Integer maxRows = request.getMaxRows();
        
        log.info("开始执行统计查询: connectionIds={}, sql长度={}, pageSize={}", 
            connectionIds, sql != null ? sql.length() : 0, pageSize);
        
        // 检查连接ID列表是否为空
        if (connectionIds == null || connectionIds.isEmpty()) {
            log.error("连接ID列表为空");
            onError.accept(new RuntimeException("连接ID列表不能为空"));
            onComplete.run();
            return;
        }
        
        // 创建CompletableFuture列表用于追踪所有数据源的查询状态
        List<CompletableFuture<Void>> futures = new ArrayList<>();
        CountDownLatch completionLatch = new CountDownLatch(connectionIds.size());
        
        // 为每个数据源创建异步查询任务
        for (Long connectionId : connectionIds) {
            log.debug("为连接 {} 创建查询任务", connectionId);
            CompletableFuture<Void> future = CompletableFuture.runAsync(() -> {
                ConnectionConfig config = null;
                try {
                    config = repository.findById(connectionId)
                            .orElseThrow(() -> new RuntimeException("连接配置不存在: " + connectionId));
                    
                    // 执行查询并流式返回结果
                    executeQueryForConnection(config, sql, pageSize, maxRows, onResult);
                    
                } catch (Exception e) {
                    log.error("数据源 {} 查询失败", connectionId, e);
                    StatisticsQueryResult errorResult = new StatisticsQueryResult();
                    errorResult.setConnectionId(connectionId);
                    errorResult.setConnectionName(config != null ? config.getName() : "未知");
                    errorResult.setStatus("FAILED");
                    errorResult.setErrorMessage(e.getMessage());
                    onResult.accept(errorResult);
                } finally {
                    completionLatch.countDown();
                }
            }, executorService);
            
            futures.add(future);
        }
        
        // 等待所有查询完成
        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]))
                .thenRun(() -> {
                    try {
                        // 等待所有查询真正完成
                        completionLatch.await(5, TimeUnit.MINUTES);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        log.error("等待查询完成被中断", e);
                    }
                    onComplete.run();
                })
                .exceptionally(ex -> {
                    log.error("查询执行过程中发生错误", ex);
                    onError.accept(ex);
                    return null;
                });
    }
    
    /**
     * 为单个连接执行查询（分页流式返回）
     */
    private void executeQueryForConnection(
            ConnectionConfig config,
            String originalSql,
            Integer pageSize,
            Integer maxRows,
            java.util.function.Consumer<StatisticsQueryResult> onResult) throws SQLException {
        
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        
        // 跳过Redis，因为统计查询主要是SQL数据库
        if (dbType == DatabaseType.REDIS) {
            StatisticsQueryResult result = new StatisticsQueryResult();
            result.setConnectionId(config.getId());
            result.setConnectionName(config.getName());
            result.setStatus("FAILED");
            result.setErrorMessage("统计查询暂不支持Redis数据源");
            onResult.accept(result);
            return;
        }
        
        ConnectionDTO connectionDTO = convertToDTO(config);
        Connection conn = null;
        
        try {
            conn = connectionManager.getConnection(config.getId(), connectionDTO, dbType);
            
            // 替换动态参数
            String sql = replaceDynamicParams(originalSql, config);
            
            // 去除注释
            sql = removeComments(sql);
            
            // 移除末尾的分号
            if (sql.endsWith(";")) {
                sql = sql.substring(0, sql.length() - 1).trim();
            }
            
            // 验证为SELECT查询
            if (!sql.toLowerCase().trim().startsWith("select")) {
                throw new RuntimeException("统计查询只支持SELECT语句");
            }
            
            // 计算总记录数
            long total = getTotalCount(conn, sql);
            log.info("数据源 {} 总记录数: {}", config.getId(), total);
            
            // 如果没有数据，发送一个空结果
            if (total == 0) {
                StatisticsQueryResult emptyResult = new StatisticsQueryResult();
                emptyResult.setConnectionId(config.getId());
                emptyResult.setConnectionName(config.getName());
                emptyResult.setStatus("SUCCESS");
                emptyResult.setRecords(new ArrayList<>());
                emptyResult.setTotal(0L);
                emptyResult.setCurrentPage(0);
                emptyResult.setPageSize(pageSize);
                emptyResult.setHasMore(false);
                emptyResult.setExecutionTimeMs(0L);
                onResult.accept(emptyResult);
                return;
            }
            
            // 计算总页数
            int totalPages = (int) Math.ceil((double) total / pageSize);
            log.info("数据源 {} 总页数: {}", config.getId(), totalPages);
            
            // 分页查询，流式返回
            int processedRows = 0;
            for (int page = 1; page <= totalPages; page++) {
                // 检查是否超过最大行数限制
                if (maxRows != null && processedRows >= maxRows) {
                    break;
                }
                
                long startTime = System.currentTimeMillis();
                
                // 执行分页查询
                String pageSql = buildPageSql(sql, page, pageSize, conn);
                log.debug("数据源 {} 执行分页查询，页码: {}, SQL: {}", config.getId(), page, pageSql);
                List<Map<String, Object>> records = executePageQuery(conn, pageSql);
                log.info("数据源 {} 第 {} 页查询完成，返回 {} 条记录", config.getId(), page, records.size());
                
                // 计算实际返回的行数（可能受maxRows限制）
                int actualPageSize = records.size();
                if (maxRows != null && processedRows + actualPageSize > maxRows) {
                    int remainingRows = maxRows - processedRows;
                    records = records.subList(0, remainingRows);
                    actualPageSize = records.size();
                }
                
                processedRows += actualPageSize;
                
                long executionTime = System.currentTimeMillis() - startTime;
                
                // 构建结果并发送
                StatisticsQueryResult result = new StatisticsQueryResult();
                result.setConnectionId(config.getId());
                result.setConnectionName(config.getName());
                result.setStatus("IN_PROGRESS");
                result.setRecords(records);
                result.setTotal(total);
                result.setCurrentPage(page);
                result.setPageSize(pageSize);
                result.setHasMore(page < totalPages && (maxRows == null || processedRows < maxRows));
                result.setExecutionTimeMs(executionTime);
                
                onResult.accept(result);
                
                // 如果已达到最大行数限制，停止查询
                if (maxRows != null && processedRows >= maxRows) {
                    break;
                }
                
                // 短暂休眠，避免过于频繁的查询
                try {
                    Thread.sleep(10);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new SQLException("查询被中断", e);
                }
            }
            
            // 发送完成状态
            StatisticsQueryResult completeResult = new StatisticsQueryResult();
            completeResult.setConnectionId(config.getId());
            completeResult.setConnectionName(config.getName());
            completeResult.setStatus("SUCCESS");
            completeResult.setTotal(total);
            completeResult.setCurrentPage(totalPages);
            completeResult.setPageSize(pageSize);
            completeResult.setHasMore(false);
            onResult.accept(completeResult);
            
        } finally {
            // 注意：这里不关闭连接，因为连接由ConnectionManager管理
            // 如果需要关闭，应该通过ConnectionManager.closeConnection方法
        }
    }
    
    /**
     * 获取总记录数
     */
    private long getTotalCount(Connection conn, String sql) throws SQLException {
        String countSql = "SELECT COUNT(*) as total FROM (" + sql + ") t";
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(countSql)) {
            if (rs.next()) {
                return rs.getLong("total");
            }
        }
        return 0;
    }
    
    /**
     * 执行分页查询
     */
    private List<Map<String, Object>> executePageQuery(Connection conn, String pageSql) throws SQLException {
        List<Map<String, Object>> records = new ArrayList<>();
        
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(pageSql)) {
            ResultSetMetaData metaData = rs.getMetaData();
            int columnCount = metaData.getColumnCount();
            
            while (rs.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= columnCount; i++) {
                    String columnName = metaData.getColumnLabel(i);
                    Object value = convertResultSetValue(rs, metaData, i);
                    row.put(columnName, value);
                }
                records.add(row);
            }
        }
        
        return records;
    }
    
    /**
     * 转换ResultSet中的值（复用QueryServiceImpl的逻辑）
     */
    private Object convertResultSetValue(ResultSet rs, ResultSetMetaData metaData, int columnIndex) throws SQLException {
        Object value = rs.getObject(columnIndex);
        
        if (value == null) {
            return null;
        }
        
        String className = value.getClass().getName();
        
        // 处理Oracle特定类型
        if (className.startsWith("oracle.sql.TIMESTAMP")) {
            try {
                Timestamp timestamp = rs.getTimestamp(columnIndex);
                return timestamp != null ? timestamp : value.toString();
            } catch (SQLException e) {
                return value.toString();
            }
        }
        
        if (className.startsWith("oracle.sql.DATE")) {
            try {
                java.sql.Date date = rs.getDate(columnIndex);
                return date != null ? date : value.toString();
            } catch (SQLException e) {
                return value.toString();
            }
        }
        
        if (className.startsWith("oracle.sql.NUMBER")) {
            try {
                java.math.BigDecimal bd = rs.getBigDecimal(columnIndex);
                return bd != null ? bd : value.toString();
            } catch (SQLException e) {
                return value.toString();
            }
        }
        
        if (className.startsWith("oracle.")) {
            return convertNonStandardToSafe(rs, metaData, columnIndex, value);
        }
        // 达梦(DM)驱动类型含 DmProperties/EPGroup 等循环引用，Jackson 序列化会 StackOverflow
        if (className.startsWith("dm.")) {
            return convertNonStandardToSafe(rs, metaData, columnIndex, value);
        }
        if (!isJacksonSafeValue(value)) {
            return convertNonStandardToSafe(rs, metaData, columnIndex, value);
        }
        return value;
    }
    
    private Object convertNonStandardToSafe(ResultSet rs, ResultSetMetaData metaData, int columnIndex, Object value) {
        try {
            int sqlType = metaData.getColumnType(columnIndex);
            switch (sqlType) {
                case Types.TIMESTAMP:
                case Types.TIMESTAMP_WITH_TIMEZONE:
                    Timestamp ts = rs.getTimestamp(columnIndex);
                    return ts != null ? ts : value.toString();
                case Types.DATE:
                    java.sql.Date d = rs.getDate(columnIndex);
                    return d != null ? d : value.toString();
                case Types.TIME:
                    Time t = rs.getTime(columnIndex);
                    return t != null ? t : value.toString();
                case Types.DECIMAL:
                case Types.NUMERIC:
                    java.math.BigDecimal bd = rs.getBigDecimal(columnIndex);
                    return bd != null ? bd : value.toString();
                default:
                    return value.toString();
            }
        } catch (Exception e) {
            return value.toString();
        }
    }
    
    private boolean isJacksonSafeValue(Object value) {
        return value == null || value instanceof String || value instanceof Number || value instanceof Boolean
                || value instanceof java.util.Date || value instanceof java.sql.Date || value instanceof java.sql.Time
                || value instanceof java.sql.Timestamp || value instanceof byte[];
    }
    
    /**
     * 构建分页SQL
     */
    private String buildPageSql(String sql, Integer current, Integer size, Connection conn) throws SQLException {
        String dbProductName = conn.getMetaData().getDatabaseProductName().toLowerCase();
        
        if (dbProductName.contains("mysql")) {
            int offset = (current - 1) * size;
            return sql + " LIMIT " + size + " OFFSET " + offset;
        } else if (dbProductName.contains("gauss")) {
            int offset = (current - 1) * size;
            return sql + " LIMIT " + size + " OFFSET " + offset;
        // @AI-Begin Pg8Sp 20260717 Claude
        } else if (dbProductName.contains("postgres")) {
            // PostgreSQL 原生支持 LIMIT/OFFSET 分页
            int offset = (current - 1) * size;
            return sql + " LIMIT " + size + " OFFSET " + offset;
        // @AI-End Pg8Sp 20260717 Claude
        } else if (dbProductName.contains("oracle")) {
            int start = (current - 1) * size + 1;
            int end = current * size;
            return "SELECT * FROM (SELECT ROWNUM rn, t.* FROM (" + sql + ") t WHERE ROWNUM <= " + end + 
                   ") WHERE rn >= " + start;
        } else if (dbProductName.contains("dm")) {
            int offset = (current - 1) * size;
            return sql + " LIMIT " + size + " OFFSET " + offset;
        } else {
            int offset = (current - 1) * size;
            return sql + " LIMIT " + size + " OFFSET " + offset;
        }
    }
    
    /**
     * 替换动态参数（复用BatchExecutionServiceImpl的逻辑）
     */
    private String replaceDynamicParams(String sql, ConnectionConfig config) {
        if (sql == null || sql.isEmpty()) {
            return sql;
        }
        
        if (config.getDynamicParams() == null || config.getDynamicParams().trim().isEmpty()) {
            return sql;
        }
        
        try {
            Map<String, String> params = objectMapper.readValue(
                config.getDynamicParams(),
                new TypeReference<Map<String, String>>() {}
            );
            
            if (params == null || params.isEmpty()) {
                return sql;
            }
            
            String result = sql;
            for (Map.Entry<String, String> entry : params.entrySet()) {
                String paramName = entry.getKey();
                String paramValue = entry.getValue();
                
                if (paramName == null || paramName.trim().isEmpty()) {
                    continue;
                }
                
                String pattern = "\\$\\{" + java.util.regex.Pattern.quote(paramName.trim()) + "\\}";
                result = result.replaceAll(pattern, paramValue != null ? paramValue : "");
            }
            
            return result;
        } catch (Exception e) {
            log.warn("替换动态参数失败，使用原始SQL: {}", e.getMessage());
            return sql;
        }
    }
    
    /**
     * 去除SQL注释
     */
    private String removeComments(String sql) {
        if (sql == null || sql.trim().isEmpty()) {
            return sql;
        }
        
        StringBuilder result = new StringBuilder();
        int len = sql.length();
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;
        boolean inLineComment = false;
        boolean inBlockComment = false;
        
        for (int i = 0; i < len; i++) {
            char c = sql.charAt(i);
            char nextChar = i < len - 1 ? sql.charAt(i + 1) : '\0';
            
            if (!inSingleQuote && !inDoubleQuote && !inBlockComment && !inLineComment && c == '-' && nextChar == '-') {
                inLineComment = true;
                i++;
                continue;
            }
            
            if (inLineComment) {
                if (c == '\n') {
                    inLineComment = false;
                    result.append(c);
                }
                continue;
            }
            
            if (!inSingleQuote && !inDoubleQuote && !inLineComment && c == '/' && nextChar == '*') {
                inBlockComment = true;
                i++;
                continue;
            }
            
            if (inBlockComment) {
                if (c == '*' && nextChar == '/') {
                    inBlockComment = false;
                    i++;
                }
                continue;
            }
            
            if (c == '\'' && !inDoubleQuote && !inLineComment && !inBlockComment) {
                inSingleQuote = !inSingleQuote;
            }
            
            if (c == '"' && !inSingleQuote && !inLineComment && !inBlockComment) {
                inDoubleQuote = !inDoubleQuote;
            }
            
            result.append(c);
        }
        
        return result.toString();
    }
    
    /**
     * 转换ConnectionConfig为ConnectionDTO（复用ConnectionServiceImpl的逻辑）
     */
    private ConnectionDTO convertToDTO(ConnectionConfig config) {
        ConnectionDTO dto = new ConnectionDTO();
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
        // @AI-Begin Lm7Ts 20261009 Claude Code
        // 该 DTO 用于建立物理连接：必须带上 Oracle 连接方式与登录身份，
        // 否则 SERVICE_NAME 会被兜底成 SID，SYSDBA/SYSOPER 会退化为普通登录。
        dto.setConnectType(config.getConnectType());
        dto.setOracleLoginRole(config.getOracleLoginRole());
        // @AI-End Lm7Ts 20261009 Claude Code

        if (config.getDynamicParams() != null && !config.getDynamicParams().trim().isEmpty()) {
            try {
                Map<String, String> params = objectMapper.readValue(
                    config.getDynamicParams(),
                    new TypeReference<Map<String, String>>() {}
                );
                dto.setDynamicParams(params);
            } catch (Exception e) {
                log.warn("反序列化动态参数失败", e);
                dto.setDynamicParams(new HashMap<>());
            }
        } else {
            dto.setDynamicParams(new HashMap<>());
        }
        
        return dto;
    }
}

