package com.database.service.impl;

import com.database.common.PageResult;
// @AI-Begin H6rN4 20261204 Claude Code
import com.database.dto.DeleteRecordsDTO;
// @AI-End H6rN4 20261204 Claude Code
import com.database.dto.GuardResult;
import com.database.dto.QueryDTO;
import com.database.dto.UpdateDTO;
import com.database.enums.DatabaseType;
import com.database.exception.ConfirmRequiredException;
import com.database.model.ConnectionConfig;
import com.database.model.QueryHistory;
import com.database.model.SlowQueryLog;
import com.database.repository.ConnectionConfigRepository;
import com.database.repository.SlowQueryLogRepository;
import com.database.service.MaskingService;
import com.database.service.QueryHistoryService;
import com.database.service.QueryService;
import com.database.service.SqlGuardService;
import com.database.service.SystemSettingsService;
import com.database.util.ConnectionManager;
// @AI-Begin S5vB8 20261204 Claude Code
import com.database.util.RowidSqlSupport;
// @AI-End S5vB8 20261204 Claude Code
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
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
    // @AI-Begin Qi3Hk 20260625 Claude
    private final SqlGuardService sqlGuardService;
    // @AI-End Qi3Hk 20260625 Claude
    // @AI-Begin Qm9Mk 20260625 Claude
    private final MaskingService maskingService;
    // @AI-End Qm9Mk 20260625 Claude
    // @AI-Begin Qs1Sq 20260625 Claude
    private final SlowQueryLogRepository slowQueryLogRepository;
    private final SystemSettingsService systemSettingsService;
    // @AI-End Qs1Sq 20260625 Claude
    
    @Override
    public PageResult<Map<String, Object>> executeQuery(QueryDTO dto) {
        Long connectionId = dto.getConnectionId();
        if (connectionId == null) {
            throw new RuntimeException("connectionId不能为空");
        }
        ConnectionConfig config = repository.findById(connectionId)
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
        history.setConnectionId(connectionId);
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
                // @AI-Begin L3dV5 20261016 Claude Code
                // 页签会话路由：携带 sessionId 时使用该页签独立物理连接
                Connection conn = getQueryConnection(connectionId, dto.getSessionId(), config, dbType);
                // @AI-End L3dV5 20261016 Claude Code
                
                String sql = originalSql;
                
                // 去除注释
                sql = removeComments(sql);
                
                // 移除末尾的分号，避免在子查询中导致语法错误
                if (sql.endsWith(";")) {
                    sql = sql.substring(0, sql.length() - 1).trim();
                }
                
                // 再次验证（双重保险），同时支持 CTE/WITH 查询
                // @AI-Begin S2xV9 20260715 Claude
                String lowerSql = sql.toLowerCase().trim();
                if (!lowerSql.startsWith("select") && !lowerSql.startsWith("with")) {
                    throw new RuntimeException("执行查询功能只能执行 SELECT 查询");
                }
                // @AI-End S2xV9 20260715 Claude
                
                result = executeSelectQuery(conn, sql, dto.getCurrent(), dto.getSize());
            }
            
            long executionTime = System.currentTimeMillis() - startTime;
            history.setExecutionStatus("SUCCESS");
            history.setExecutionTimeMs(executionTime);
            if (history.getAffectedRows() == null && result.getTotal() != null) {
                history.setAffectedRows(result.getTotal().intValue());
            }
            historyService.save(history);

            // @AI-Begin Qk2Mk 20260625 Claude
            // 结果组装的单一出口处统一脱敏，避免明文随结果返回
            // @AI-Begin C9wP4 20261204 Claude Code
            // ROWID 是删除/保存的定位列，被脱敏改写会导致按 ROWID 操作静默失效
            maskPreservingRowid(result.getRecords(), getCurrentRole());
            // @AI-End C9wP4 20261204 Claude Code
            // @AI-End Qk2Mk 20260625 Claude

            // @AI-Begin Qs2Sq 20260625 Claude
            recordSlowQuery(config, originalSql, sqlType, executionTime);
            // @AI-End Qs2Sq 20260625 Claude

            return result;
        } catch (Exception e) {
            long executionTime = System.currentTimeMillis() - startTime;
            history.setExecutionStatus("FAILED");
            history.setErrorMessage(e.getMessage());
            history.setExecutionTimeMs(executionTime);
            historyService.save(history);
            
            log.error("执行SQL失败", e);
            // @AI-Begin M4eW6 20261016 Claude Code
            // 失败善后按会话维度分流：页签会话只摘除/标记自己的连接，不波及同连接其他页签
            handleQueryFailure(connectionId, dto.getSessionId(), e);
            // @AI-End M4eW6 20261016 Claude Code
            throw new RuntimeException("执行SQL失败: " + summarizeException(e));
        }
    }

    // @AI-Begin B8kN3 20261204 Claude Code
    /** mask 前暂存各行的 ROWID 原值，mask 后恢复：ROWID 是定位列，不能被脱敏规则改写 */
    private void maskPreservingRowid(List<Map<String, Object>> records, String role) {
        if (records == null || records.isEmpty()) {
            maskingService.mask(records, role);
            return;
        }
        // IdentityHashMap 以行对象身份为键，避免 Map.equals 把内容相同的两行当成同一行
        Map<Map<String, Object>, Object[]> savedRowids = new IdentityHashMap<>();
        for (Map<String, Object> row : records) {
            if (row == null) {
                continue;
            }
            for (Map.Entry<String, Object> entry : row.entrySet()) {
                String key = entry.getKey();
                if (key != null && (RowidSqlSupport.ROWID_COLUMN.equalsIgnoreCase(key)
                        || RowidSqlSupport.ROWID_ALIAS.equalsIgnoreCase(key))) {
                    savedRowids.put(row, new Object[]{key, entry.getValue()});
                    break;
                }
            }
        }
        maskingService.mask(records, role);
        for (Map.Entry<Map<String, Object>, Object[]> saved : savedRowids.entrySet()) {
            saved.getKey().put((String) saved.getValue()[0], saved.getValue()[1]);
        }
    }
    // @AI-End B8kN3 20261204 Claude Code

    @Override
    public int executeUpdate(QueryDTO dto) {
        Long connectionId = dto.getConnectionId();
        if (connectionId == null) {
            throw new RuntimeException("connectionId不能为空");
        }
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));

        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());

        String originalSql = dto.getSql().trim();

        // @AI-Begin Qg6Hk 20260625 Claude
        // 写操作执行前安全预检：READ_ONLY 直接拦截，命中危险规则且未确认则要求二次确认
        GuardResult guard = sqlGuardService.inspect(originalSql, config);
        if (guard.isBlocked()) {
            throw new AccessDeniedException("该连接为只读，禁止执行写操作: " + guard.getHitRules());
        }
        if (guard.isNeedConfirm() && !Boolean.TRUE.equals(dto.getConfirmed())) {
            throw new ConfirmRequiredException(guard);
        }
        // @AI-End Qg6Hk 20260625 Claude

        String sqlType = detectSqlType(originalSql);
        long startTime = System.currentTimeMillis();
        QueryHistory history = new QueryHistory();
        history.setConnectionId(connectionId);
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
                // @AI-Begin N5fX7 20261016 Claude Code
                // 页签会话路由：携带 sessionId 时使用该页签独立物理连接
                Connection conn = getQueryConnection(connectionId, dto.getSessionId(), config, dbType);
                // @AI-End N5fX7 20261016 Claude Code
                String sql = originalSql;
                
                // 去除注释
                sql = removeComments(sql);
                
                // 判断是否为PL/SQL块
                boolean isPlSqlBlock = isPlSqlBlock(sql);
                
                // 对于Oracle PL/SQL块，需要特殊处理
                // @AI-Begin W2mK8 20261215 Claude Code
                if (isPlSqlBlock && (dbType == DatabaseType.ORACLE || dbType == DatabaseType.DM)) {
                // @AI-End W2mK8 20261215 Claude Code
                    // Oracle PL/SQL块：
                    // 1. 移除末尾的 /（文件分隔符，JDBC不需要）
                    // 2. 但必须保留END后面的分号
                    if (sql.endsWith("/")) {
                        sql = sql.substring(0, sql.length() - 1).trim();
                    }
                    // 确保END后面有分号（Oracle PL/SQL块必须）
                    String upperSql = sql.toUpperCase().trim();
                    if (upperSql.endsWith("END") && !sql.trim().endsWith(";")) {
                        sql = sql.trim() + ";";
                    }
                } else {
                    // 普通SQL语句：移除末尾的分号
                    if (sql.endsWith(";")) {
                        sql = sql.substring(0, sql.length() - 1).trim();
                    }
                }
                
                affectedRows = executeUpdate(conn, sql, dbType, isPlSqlBlock);
            }
            
            long executionTime = System.currentTimeMillis() - startTime;
            history.setExecutionStatus("SUCCESS");
            history.setAffectedRows(affectedRows);
            history.setExecutionTimeMs(executionTime);
            historyService.save(history);

            // @AI-Begin Qs3Sq 20260625 Claude
            recordSlowQuery(config, originalSql, sqlType, executionTime);
            // @AI-End Qs3Sq 20260625 Claude

            return affectedRows;
        } catch (Exception e) {
            long executionTime = System.currentTimeMillis() - startTime;
            history.setExecutionStatus("FAILED");
            history.setErrorMessage(e.getMessage());
            history.setExecutionTimeMs(executionTime);
            historyService.save(history);
            
            log.error("执行更新失败", e);
            // @AI-Begin O6gY8 20261016 Claude Code
            // 失败善后按会话维度分流：页签会话只摘除/标记自己的连接，不波及同连接其他页签
            handleQueryFailure(connectionId, dto.getSessionId(), e);
            // @AI-End O6gY8 20261016 Claude Code
            throw new RuntimeException("执行更新失败: " + summarizeException(e));
        }
    }
    
    // @AI-Begin K2cU4 20261016 Claude Code
    /**
     * 查询/事务连接的统一入口：dto 携带 sessionId（查询页签）时使用会话级物理连接，
     * 同一保存连接的不同页签各持一条连接、事务互不干扰；否则保持共享缓存旧行为。
     */
    private Connection getQueryConnection(Long connectionId, String sessionId, ConnectionConfig config, DatabaseType dbType) throws SQLException {
        if (sessionId != null && !sessionId.trim().isEmpty()) {
            return connectionManager.getSessionConnection(connectionId, sessionId.trim(), convertToDTO(config), dbType);
        }
        return connectionManager.getConnection(connectionId, convertToDTO(config), dbType);
    }

    /** 执行失败的连接善后：通信异常摘除坏缓存供惰性重建，其余异常标记脏供复用前回滚；按会话维度分流 */
    private void handleQueryFailure(Long connectionId, String sessionId, Exception e) {
        boolean hasSession = sessionId != null && !sessionId.trim().isEmpty();
        if (isCommunicationException(e)) {
            try {
                // 仅摘除坏 wrapper 供下次惰性重建，不能写删除墓碑：配置行仍然存活
                if (hasSession) {
                    connectionManager.evictSessionConnection(connectionId, sessionId.trim());
                } else {
                    connectionManager.evictCachedConnection(connectionId);
                }
            } catch (Exception ignored) {
                // ignore
            }
        } else {
            // 非通信异常：连接仍存活，标记为脏，复用前由 ConnectionManager 回滚清理遗留事务
            if (hasSession) {
                connectionManager.markSessionConnectionDirty(connectionId, sessionId.trim());
            } else {
                connectionManager.markConnectionDirty(connectionId);
            }
        }
    }
    // @AI-End K2cU4 20261016 Claude Code

    // @AI-Begin Qm8In 20260625 Claude
    @Override
    public GuardResult inspect(QueryDTO dto) {
        Long connectionId = dto.getConnectionId();
        if (connectionId == null) {
            throw new RuntimeException("connectionId不能为空");
        }
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        return sqlGuardService.inspect(dto.getSql() == null ? "" : dto.getSql().trim(), config);
    }
    // @AI-End Qm8In 20260625 Claude

    @Override
    public void updateRecord(UpdateDTO dto) {
        Long connectionId = dto.getConnectionId();
        if (connectionId == null) {
            throw new RuntimeException("connectionId不能为空");
        }
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        
        try {
            // @AI-Begin P7hZ9 20261016 Claude Code
            // 页签会话路由：行内编辑并入该页签独立的事务上下文
            Connection conn = getQueryConnection(connectionId, dto.getSessionId(), config, dbType);
            // @AI-End P7hZ9 20261016 Claude Code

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
            
            // 使用带超时的PreparedStatement，避免长时间阻塞
            try (PreparedStatement ps = connectionManager.prepareStatementWithTimeout(conn, sql.toString(), dbType)) {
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

    // @AI-Begin P4cM9 20261204 Claude Code
    /**
     * 按 ROWID 删除查询结果行：仅 Oracle/达梦 支持，逐条执行 DELETE 并累加影响行数。
     * 携带 sessionId 时并入库该页签独立的事务上下文。
     */
    @Override
    public int deleteRecords(DeleteRecordsDTO dto) {
        Long connectionId = dto.getConnectionId();
        if (connectionId == null) {
            throw new RuntimeException("connectionId不能为空");
        }
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));

        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        if (dbType != DatabaseType.ORACLE && dbType != DatabaseType.DM) {
            throw new RuntimeException("仅 Oracle/达梦 支持按 ROWID 删除记录");
        }
        if (dto.getRowids() == null || dto.getRowids().isEmpty()) {
            throw new RuntimeException("未提供待删除的 ROWID");
        }

        String deleteSql = "DELETE FROM " + dto.getTableName() + " WHERE ROWID = ?";
        try {
            // 页签会话路由：删除并入该页签独立的事务上下文
            Connection conn = getQueryConnection(connectionId, dto.getSessionId(), config, dbType);
            int affectedRows = 0;
            for (String rowid : dto.getRowids()) {
                // 使用带超时的 PreparedStatement，避免长时间阻塞
                try (PreparedStatement ps = connectionManager.prepareStatementWithTimeout(conn, deleteSql, dbType)) {
                    ps.setString(1, rowid);
                    affectedRows += ps.executeUpdate();
                }
            }
            return affectedRows;
        } catch (SQLException e) {
            log.error("删除记录失败", e);
            throw new RuntimeException("删除记录失败: " + e.getMessage());
        }
    }
    // @AI-End P4cM9 20261204 Claude Code

    @Override
    public void setAutoCommit(Long connectionId, boolean autoCommit, String sessionId) {
        if (connectionId == null) {
            throw new RuntimeException("connectionId不能为空");
        }
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));

        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());

        try {
            // @AI-Begin Q8iA1 20261016 Claude Code
            // 页签会话级设置只作用于该页签的物理连接，且不写回连接配置：
            // 提交模式是页签私有状态，持久化会串到同连接的其他页签
            boolean hasSession = sessionId != null && !sessionId.trim().isEmpty();
            Connection conn = getQueryConnection(connectionId, sessionId, config, dbType);
            conn.setAutoCommit(autoCommit);
            if (!hasSession) {
                config.setAutoCommit(autoCommit);
                repository.save(config);
            }
            // @AI-End Q8iA1 20261016 Claude Code
        } catch (SQLException e) {
            log.error("设置自动提交失败", e);
            throw new RuntimeException("设置自动提交失败: " + e.getMessage());
        }
    }

    @Override
    public void commit(Long connectionId, String sessionId) {
        if (connectionId == null) {
            throw new RuntimeException("connectionId不能为空");
        }
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));

        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());

        try {
            // @AI-Begin R9jB2 20261016 Claude Code
            Connection conn = getQueryConnection(connectionId, sessionId, config, dbType);
            // @AI-End R9jB2 20261016 Claude Code
            conn.commit();
        } catch (SQLException e) {
            log.error("提交事务失败", e);
            throw new RuntimeException("提交事务失败: " + e.getMessage());
        }
    }

    @Override
    public void rollback(Long connectionId, String sessionId) {
        if (connectionId == null) {
            throw new RuntimeException("connectionId不能为空");
        }
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));

        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());

        try {
            // @AI-Begin S0kC3 20261016 Claude Code
            Connection conn = getQueryConnection(connectionId, sessionId, config, dbType);
            // @AI-End S0kC3 20261016 Claude Code
            conn.rollback();
        } catch (SQLException e) {
            log.error("回滚事务失败", e);
            throw new RuntimeException("回滚事务失败: " + e.getMessage());
        }
    }
    
    // @AI-Begin Rb3Kz 20260804 Claude
    /**
     * 手动提交模式下 SQL 执行失败后回滚事务。
     * PostgreSQL 事务失败后进入 aborted 状态，后续语句会被忽略（SQLState 25P02），
     * 必须回滚才能继续；自动提交模式下由驱动自动回滚单条语句，无需应用介入。
     */
    private void rollbackIfManualCommit(Connection conn) {
        if (conn == null) {
            return;
        }
        try {
            if (!conn.isClosed() && !conn.getAutoCommit()) {
                conn.rollback();
            }
        } catch (SQLException re) {
            log.warn("失败后回滚事务异常，忽略: {}", re.getMessage());
        }
    }
    // @AI-End Rb3Kz 20260804 Claude

    private PageResult<Map<String, Object>> executeSelectQuery(Connection conn, String sql,
            Integer current, Integer size) throws SQLException {
        DatabaseType dbType = getDatabaseType(conn);
        // @AI-Begin W9tC1 20261204 Claude Code
        // 达梦/Oracle 单表简单 SELECT 自动注入 ROWID 伪列（别名 __ROWID__），供前端按行定位；
        // 多表/聚合/视图等无法安全注入的场景保持原 SQL，count 仍用原 sql
        String dataSql = sql;
        if (RowidSqlSupport.supportsRowid(dbType)) {
            // @AI-Begin Fi9Xt 20261209 Claude Code
            RowidSqlSupport.InjectionPlan rowidPlan = RowidSqlSupport.plan(sql);
            // 视图/物化视图没有 ROWID，同义词指向不确定，一律不注入，避免查询直接报错
            if (rowidPlan != null && isRowidEligibleObject(conn, rowidPlan.getSchema(), rowidPlan.getTable())) {
                dataSql = rowidPlan.getSql();
            }
            // @AI-End Fi9Xt 20261209 Claude Code
        }
        // @AI-End W9tC1 20261204 Claude Code

        // 计算总数
        String countSql = "SELECT COUNT(*) as total FROM (" + sql + ") t";
        long total = 0;
        // @AI-Begin Ex5Kr 20260804 Claude
        try (Statement stmt = connectionManager.createStatementWithTimeout(conn, dbType);
             ResultSet rs = stmt.executeQuery(countSql)) {
            if (rs.next()) {
                total = rs.getLong("total");
            }
        } catch (SQLException e) {
            // count 失败：手动提交模式下回滚，避免 aborted 事务污染后续复用的缓存连接
            rollbackIfManualCommit(conn);
            throw e;
        }
        // @AI-End Ex5Kr 20260804 Claude
        
        // 分页查询
        // @AI-Begin Y3uD6 20261204 Claude Code
        String pageSql = buildPageSql(dataSql, current, size, conn);
        // @AI-End Y3uD6 20261204 Claude Code
        List<Map<String, Object>> records = new ArrayList<>();
        List<String> columnNames = null;
        
        // @AI-Begin Pg6Ls 20260804 Claude
        try (Statement stmt = connectionManager.createStatementWithTimeout(conn, dbType);
             ResultSet rs = stmt.executeQuery(pageSql)) {
            ResultSetMetaData metaData = rs.getMetaData();
            int columnCount = metaData.getColumnCount();

            // 获取列名（即使结果为空也要获取）
            columnNames = new ArrayList<>();
            for (int i = 1; i <= columnCount; i++) {
                columnNames.add(metaData.getColumnLabel(i));
            }

            while (rs.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= columnCount; i++) {
                    String columnName = metaData.getColumnLabel(i);
                    Object value = convertResultSetValue(rs, metaData, i);
                    row.put(columnName, value);
                }
                records.add(row);
            }
        } catch (SQLException e) {
            // 分页查询失败：手动提交模式下回滚，避免 aborted 事务污染后续复用的缓存连接
            rollbackIfManualCommit(conn);
            throw e;
        }
        // @AI-End Pg6Ls 20260804 Claude

        // @AI-Begin Z6kF5 20261204 Claude Code
        // 内部别名 __ROWID__ 归一化为对外列名 ROWID；列名同步跟随，空结果占位行也带上 ROWID 键
        RowidSqlSupport.normalizeRowidKeys(records);
        if (columnNames != null) {
            for (int i = 0; i < columnNames.size(); i++) {
                if (RowidSqlSupport.ROWID_ALIAS.equals(columnNames.get(i))) {
                    columnNames.set(i, RowidSqlSupport.ROWID_COLUMN);
                }
            }
        }
        // @AI-End Z6kF5 20261204 Claude Code

        // 如果结果为空但有列信息，创建一个空行以保留列结构
        if (records.isEmpty() && columnNames != null && !columnNames.isEmpty()) {
            Map<String, Object> emptyRow = new LinkedHashMap<>();
            for (String columnName : columnNames) {
                emptyRow.put(columnName, null);
            }
            records.add(emptyRow);
        }
        
        return new PageResult<>(records, total, current, size);
    }

    // @AI-Begin Gj2Yu 20261209 Claude Code
    /**
     * 判定 FROM 后的对象是否为可注入 ROWID 的基表。
     * 只有 TableType 明确等于 TABLE / BASE TABLE 才返回 true；
     * VIEW / MATERIALIZED VIEW / SYNONYM / 查不到 / 元数据异常 一律返回 false（保守不注入）。
     */
    private boolean isRowidEligibleObject(Connection conn, String schema, String table) {
        String tableName = unquoteIdentifier(table);
        if (conn == null || tableName == null || tableName.isEmpty()) {
            return false;
        }
        try {
            DatabaseMetaData metaData = conn.getMetaData();
            if (metaData == null) {
                return false;
            }
            String schemaPattern = resolveSchemaPattern(conn, metaData, schema);
            for (String candidate : rowidTableNameCandidates(tableName)) {
                Boolean eligible = inspectTableTypes(metaData, schemaPattern, candidate);
                if (eligible != null) {
                    return eligible;
                }
            }
            return false;
        } catch (SQLException e) {
            log.warn("判定对象是否为基表失败，跳过 ROWID 注入: schema={}, table={}, error={}",
                    schema, table, e.getMessage());
            return false;
        }
    }
    // @AI-End Gj2Yu 20261209 Claude Code

    // @AI-Begin Hk3Zv 20261209 Claude Code
    /**
     * schema 为空时依次回退：连接当前 schema → 登录用户名 → null（跨 schema 搜索）。
     * 驱动不支持 getSchema/getUserName 时只降级，绝不让整个判定失败。
     */
    // @AI-Begin Qa7Rt 20261209 Claude Code
    private static String resolveSchemaPattern(Connection conn, DatabaseMetaData metaData, String schema) {
    // @AI-End Qa7Rt 20261209 Claude Code
        String normalized = unquoteIdentifier(schema);
        if (normalized != null && !normalized.isEmpty()) {
            return normalized;
        }
        // @AI-Begin Vb3Nm 20261209 Claude Code
        // 1) 连接当前 schema：部分驱动/连接池代理未实现，失败直接降级
        try {
            String connectionSchema = conn.getSchema();
            if (connectionSchema != null && !connectionSchema.trim().isEmpty()) {
                return connectionSchema.trim();
            }
        } catch (SQLException | UnsupportedOperationException | AbstractMethodError e) {
            log.debug("读取连接 schema 失败，回退登录用户名: {}", e.getMessage());
        }
        // 2) 登录用户名
        try {
            String userName = metaData.getUserName();
            return userName == null || userName.trim().isEmpty() ? null : userName.trim();
        } catch (SQLException | UnsupportedOperationException | AbstractMethodError e) {
            log.debug("读取登录用户名失败，按跨 schema 搜索: {}", e.getMessage());
        }
        return null;
        // @AI-End Vb3Nm 20261209 Claude Code
    }
    // @AI-End Hk3Zv 20261209 Claude Code

    // @AI-Begin Il4Aw 20261209 Claude Code
    /** 依次尝试原样、全大写、全小写三种表名形态（Oracle/达梦默认大写，MySQL 原样） */
    private static List<String> rowidTableNameCandidates(String table) {
        Set<String> candidates = new LinkedHashSet<>();
        candidates.add(table);
        candidates.add(table.toUpperCase(Locale.ROOT));
        candidates.add(table.toLowerCase(Locale.ROOT));
        return new ArrayList<>(candidates);
    }
    // @AI-End Il4Aw 20261209 Claude Code

    // @AI-Begin Jm5Bx 20261209 Claude Code
    /**
     * 查询给定表名形态的元数据：命中 VIEW（含 MATERIALIZED VIEW）立即返回 false，
     * 命中 TABLE / BASE TABLE 返回 true，其它类型继续看下一行；没有定论时返回 null。
     */
    private static Boolean inspectTableTypes(DatabaseMetaData metaData, String schemaPattern, String tablePattern)
            throws SQLException {
        try (ResultSet rs = metaData.getTables(null, schemaPattern, tablePattern, null)) {
            if (rs == null) {
                return null;
            }
            while (rs.next()) {
                String tableType = rs.getString("TABLE_TYPE");
                if (tableType == null) {
                    continue;
                }
                String normalizedType = tableType.trim().toUpperCase(Locale.ROOT);
                if (normalizedType.contains("VIEW")) {
                    return Boolean.FALSE;
                }
                if ("TABLE".equals(normalizedType) || "BASE TABLE".equals(normalizedType)) {
                    return Boolean.TRUE;
                }
            }
            return null;
        }
    }
    // @AI-End Jm5Bx 20261209 Claude Code

    // @AI-Begin Kn6Cy 20261209 Claude Code
    /** 去掉标识符两侧的双引号（"SCOTT"."EMP" → SCOTT / EMP），null 原样返回 */
    private static String unquoteIdentifier(String identifier) {
        if (identifier == null) {
            return null;
        }
        String trimmed = identifier.trim();
        if (trimmed.length() >= 2 && trimmed.charAt(0) == '"'
                && trimmed.charAt(trimmed.length() - 1) == '"') {
            return trimmed.substring(1, trimmed.length() - 1);
        }
        return trimmed;
    }
    // @AI-End Kn6Cy 20261209 Claude Code

    /**
     * 从连接中获取数据库类型
     */
    private DatabaseType getDatabaseType(Connection conn) throws SQLException {
        String driverName = conn.getMetaData().getDriverName().toLowerCase();
        if (driverName.contains("oracle")) {
            return DatabaseType.ORACLE;
        } else if (driverName.contains("mysql")) {
            return DatabaseType.MYSQL;
        } else if (driverName.contains("dm")) {
            return DatabaseType.DM;
        // @AI-Begin Pg6Gt 20260717 Claude
        // GaussDB 驱动基于 PostgreSQL 派生，驱动名可能同时包含二者，故 gaussdb 判断前置以保留原行为；
        // 纯 PostgreSQL 驱动名仅含 "postgresql"，单独识别为 POSTGRESQL，避免被误判为 GAUSSDB
        } else if (driverName.contains("gaussdb")) {
            return DatabaseType.GAUSSDB;
        } else if (driverName.contains("postgresql")) {
            return DatabaseType.POSTGRESQL;
        }
        // @AI-End Pg6Gt 20260717 Claude
        return DatabaseType.MYSQL; // 默认
    }
    
    /**
     * 转换ResultSet中的值，将Oracle特定类型转换为Java标准类型
     * 避免Jackson序列化错误（如oracle.sql.TIMESTAMP包含ByteArrayInputStream）
     */
    private Object convertResultSetValue(ResultSet rs, ResultSetMetaData metaData, int columnIndex) throws SQLException {
        Object value = rs.getObject(columnIndex);
        
        if (value == null) {
            return null;
        }
        
        // 检查是否为Oracle特定类型
        String className = value.getClass().getName();
        
        // 处理Oracle TIMESTAMP类型
        if (className.startsWith("oracle.sql.TIMESTAMP")) {
            try {
                // 尝试转换为java.sql.Timestamp
                Timestamp timestamp = rs.getTimestamp(columnIndex);
                return timestamp != null ? timestamp : value.toString();
            } catch (SQLException e) {
                // 如果转换失败，返回字符串表示
                return value.toString();
            }
        }
        
        // 处理Oracle DATE类型
        if (className.startsWith("oracle.sql.DATE")) {
            try {
                java.sql.Date date = rs.getDate(columnIndex);
                return date != null ? date : value.toString();
            } catch (SQLException e) {
                return value.toString();
            }
        }
        
        // 处理Oracle NUMBER类型（可能包含无法序列化的内部属性）
        if (className.startsWith("oracle.sql.NUMBER")) {
            try {
                // 直接使用getBigDecimal获取标准Java类型
                java.math.BigDecimal bd = rs.getBigDecimal(columnIndex);
                return bd != null ? bd : value.toString();
            } catch (SQLException e) {
                // 如果转换失败，返回字符串表示
                return value.toString();
            }
        }
        
        // 处理其他Oracle特定类型
        if (className.startsWith("oracle.")) {
            return convertNonStandardTypeToSafe(rs, metaData, columnIndex, value);
        }
        
        // 处理达梦(DM)驱动类型：DmProperties、EPGroup 等含循环引用，Jackson 序列化会 StackOverflow
        if (className.startsWith("dm.")) {
            return convertNonStandardTypeToSafe(rs, metaData, columnIndex, value);
        }
        
        // 其他非 JDBC 标准包（如厂商内部类）统一转成可序列化类型，避免循环引用或不可序列化
        if (!isJacksonSafeType(value)) {
            return convertNonStandardTypeToSafe(rs, metaData, columnIndex, value);
        }
        
        return value;
    }
    
    /**
     * 按 SQL 类型尝试转为标准类型，失败则 toString，保证可被 Jackson 安全序列化
     */
    private Object convertNonStandardTypeToSafe(ResultSet rs, ResultSetMetaData metaData, int columnIndex, Object value) {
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
                case Types.CLOB:
                case Types.NCLOB:
                    java.sql.Clob clob = rs.getClob(columnIndex);
                    return clob != null ? clob.getSubString(1, (int) Math.min(clob.length(), 65535)) : null;
                case Types.BLOB:
                    java.sql.Blob blob = rs.getBlob(columnIndex);
                    return blob != null ? "[BLOB, length=" + blob.length() + "]" : null;
                default:
                    return value.toString();
            }
        } catch (Exception e) {
            return value.toString();
        }
    }
    
    /**
     * 判断是否为 Jackson 可安全序列化的简单类型（避免驱动内部对象含循环引用导致 StackOverflow）
     */
    private boolean isJacksonSafeType(Object value) {
        if (value == null) {
            return true;
        }
        return value instanceof String
                || value instanceof Number
                || value instanceof Boolean
                || value instanceof java.util.Date
                || value instanceof java.sql.Date
                || value instanceof java.sql.Time
                || value instanceof java.sql.Timestamp
                || value instanceof byte[];
    }
    
    private int executeUpdate(Connection conn, String sql, DatabaseType dbType, boolean isPlSqlBlock) throws SQLException {
        // 使用带超时的Statement，避免长时间阻塞
        // @AI-Begin Up7Qm 20260804 Claude
        try (Statement stmt = connectionManager.createStatementWithTimeout(conn, dbType)) {
            // 对于Oracle PL/SQL块，使用executeUpdate执行
            // @AI-Begin N5pV3 20261215 Claude Code
            if (isPlSqlBlock && (dbType == DatabaseType.ORACLE || dbType == DatabaseType.DM)) {
            // @AI-End N5pV3 20261215 Claude Code
                // 确保END后面有分号
                String upperSql = sql.toUpperCase().trim();
                if (upperSql.endsWith("END") && !sql.trim().endsWith(";")) {
                    sql = sql.trim() + ";";
                }
                return stmt.executeUpdate(sql);
            } else {
                // 普通SQL语句
                return stmt.executeUpdate(sql);
            }
        } catch (SQLException e) {
            // 写操作失败：手动提交模式下回滚，避免 aborted 事务污染后续复用的缓存连接
            rollbackIfManualCommit(conn);
            throw e;
        }
        // @AI-End Up7Qm 20260804 Claude
    }

    private String summarizeException(Throwable e) {
        if (e == null) {
            return "未知错误";
        }
        SQLException se = findSQLException(e);
        if (se != null) {
            String msg = se.getMessage();
            String sqlState = se.getSQLState();
            int code = se.getErrorCode();
            if (msg == null || msg.trim().isEmpty()) {
                msg = se.getClass().getSimpleName();
            }
            return String.format("%s (SQLState=%s, ErrorCode=%d)", msg, sqlState, code);
        }
        String msg = e.getMessage();
        return (msg == null || msg.trim().isEmpty()) ? e.getClass().getSimpleName() : msg;
    }

    private boolean isCommunicationException(Throwable e) {
        SQLException se = findSQLException(e);
        String msg = (se != null ? se.getMessage() : (e != null ? e.getMessage() : null));
        if (msg == null) {
            return false;
        }
        String m = msg.toLowerCase();
        return m.contains("communication") ||
                m.contains("connection reset") ||
                m.contains("broken pipe") ||
                m.contains("io error") ||
                m.contains("socket") ||
                m.contains("unexpected end of stream");
    }

    private SQLException findSQLException(Throwable e) {
        Throwable cur = e;
        while (cur != null) {
            if (cur instanceof SQLException) {
                return (SQLException) cur;
            }
            cur = cur.getCause();
        }
        return null;
    }
    
    /**
     * 去除SQL中的注释
     * 正确处理单行注释（--）和块注释（/** *\/），同时保留字符串中的内容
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
            
            // 处理单行注释
            if (!inSingleQuote && !inDoubleQuote && !inBlockComment && !inLineComment && c == '-' && nextChar == '-') {
                inLineComment = true;
                i++; // 跳过第二个 '-'
                continue;
            }
            
            if (inLineComment) {
                // 注释内容不添加到结果中
                if (c == '\n') {
                    inLineComment = false;
                    // 换行符保留，用于保持语句结构
                    result.append(c);
                }
                // 其他注释内容直接忽略
                continue;
            }
            
            // 处理块注释
            if (!inSingleQuote && !inDoubleQuote && !inBlockComment && !inLineComment && c == '/' && nextChar == '*') {
                inBlockComment = true;
                i++; // 跳过 '*'
                continue;
            }
            
            if (inBlockComment) {
                // 注释内容不添加到结果中
                if (c == '*' && nextChar == '/') {
                    inBlockComment = false;
                    i++; // 跳过 '/'
                }
                // 其他注释内容直接忽略
                continue;
            }
            
            // 处理单引号字符串
            if (!inDoubleQuote && c == '\'') {
                // 检查是否是转义的单引号（Oracle使用两个单引号表示转义）
                if (inSingleQuote && nextChar == '\'') {
                    result.append(c).append(nextChar);
                    i++; // 跳过下一个字符
                    continue;
                }
                inSingleQuote = !inSingleQuote;
                result.append(c);
                continue;
            }
            
            // 处理双引号字符串
            if (!inSingleQuote && c == '"') {
                inDoubleQuote = !inDoubleQuote;
                result.append(c);
                continue;
            }
            
            // 在字符串中，直接添加字符
            if (inSingleQuote || inDoubleQuote) {
                result.append(c);
                continue;
            }
            
            // 非注释、非字符串的字符，添加到结果中
            result.append(c);
        }
        
        return result.toString();
    }
    
    /**
     * 判断是否为PL/SQL块
     */
    private boolean isPlSqlBlock(String sql) {
        if (sql == null || sql.trim().isEmpty()) {
            return false;
        }
        String upperSql = sql.toUpperCase().trim();
        // 检查是否包含PL/SQL块的关键字
        return upperSql.contains("DECLARE") || 
               (upperSql.contains("BEGIN") && upperSql.contains("END")) ||
               upperSql.startsWith("CREATE PROCEDURE") ||
               upperSql.startsWith("CREATE OR REPLACE PROCEDURE") ||
               upperSql.startsWith("CREATE FUNCTION") ||
               upperSql.startsWith("CREATE OR REPLACE FUNCTION");
    }
    
    private String buildPageSql(String sql, Integer current, Integer size, Connection conn) throws SQLException {
        String dbProductName = conn.getMetaData().getDatabaseProductName().toLowerCase();
        
        if (dbProductName.contains("mysql")) {
            int offset = (current - 1) * size;
            return sql + " LIMIT " + size + " OFFSET " + offset;
        } else if (dbProductName.contains("gauss")) {
            // GaussDB 分页语法与 PostgreSQL 类似
            int offset = (current - 1) * size;
            return sql + " LIMIT " + size + " OFFSET " + offset;
        // @AI-Begin Pg7Pq 20260717 Claude
        } else if (dbProductName.contains("postgres")) {
            // PostgreSQL 原生支持 LIMIT/OFFSET 分页
            int offset = (current - 1) * size;
            return sql + " LIMIT " + size + " OFFSET " + offset;
        // @AI-End Pg7Pq 20260717 Claude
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
        // @AI-Begin R4vW7 20260715 Claude
        // 支持 WITH ... SELECT ... 的 CTE 查询语句
        if (upperSql.startsWith("SELECT") || upperSql.startsWith("WITH")) {
            return "SELECT";
        // @AI-End R4vW7 20260715 Claude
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
        // @AI-Begin Ka3Rq 20261009 Claude Code
        // 该 DTO 用于建立物理连接：必须带上 Oracle 连接方式与登录身份，
        // 否则 SERVICE_NAME 会被兜底成 SID，SYSDBA/SYSOPER 会退化为普通登录。
        dto.setConnectType(config.getConnectType());
        dto.setOracleLoginRole(config.getOracleLoginRole());
        // @AI-End Ka3Rq 20261009 Claude Code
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

    // @AI-Begin Qs4Sq 20260625 Claude
    /**
     * 执行耗时超过阈值时记录慢查询；记录失败不影响主流程。
     */
    private void recordSlowQuery(ConnectionConfig config, String sql, String sqlType, long executionTime) {
        try {
            long threshold = systemSettingsService.getLong("slow_query_threshold_ms", 2000L);
            if (executionTime < threshold) {
                return;
            }
            SlowQueryLog slow = new SlowQueryLog();
            slow.setConnectionId(config.getId());
            slow.setConnectionName(config.getName());
            slow.setSql(sql);
            slow.setSqlType(sqlType);
            slow.setExecutionTimeMs(executionTime);
            slow.setUsername(getCurrentUsername());
            slowQueryLogRepository.save(slow);
        } catch (Exception e) {
            log.warn("记录慢查询失败（已忽略）: {}", e.getMessage());
        }
    }
    // @AI-End Qs4Sq 20260625 Claude

    // @AI-Begin Qr3Mk 20260625 Claude
    /**
     * 获取当前用户角色（取 ROLE_ 前缀的权限并去前缀）。
     */
    private String getCurrentRole() {
        try {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication != null && authentication.getAuthorities() != null) {
                return authentication.getAuthorities().stream()
                        .map(a -> a.getAuthority())
                        .filter(a -> a != null && a.startsWith("ROLE_"))
                        .map(a -> a.substring("ROLE_".length()))
                        .findFirst()
                        .orElse(null);
            }
        } catch (Exception e) {
            log.warn("获取当前用户角色失败", e);
        }
        return null;
    }
    // @AI-End Qr3Mk 20260625 Claude
}

