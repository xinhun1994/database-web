package com.database.service.impl;

import com.database.dto.ConnectionDTO;
import com.database.dto.QueryDTO;
import com.database.enums.DatabaseType;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.ExportService;
import com.database.service.MaskingService;
import com.database.service.QueryService;
import com.database.util.ConnectionManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Service;

import javax.servlet.http.HttpServletResponse;
import java.io.PrintWriter;
import java.sql.*;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class ExportServiceImpl implements ExportService {
    
    private final ConnectionConfigRepository repository;
    private final ConnectionManager connectionManager;
    private final QueryService queryService;
    private final ObjectMapper objectMapper;
    // @AI-Begin Ex7Mk 20260625 Claude
    private final MaskingService maskingService;
    // @AI-End Ex7Mk 20260625 Claude
    
    // @AI-Begin X5pH8 20261016 Claude Code
    // 导出连接入口：dto 携带页签会话 id 时走会话级连接，导出可见页签内未提交更改；否则保持共享缓存
    private Connection getExportConnection(QueryDTO dto, ConnectionConfig config, DatabaseType dbType) throws SQLException {
        if (dto.getSessionId() != null && !dto.getSessionId().trim().isEmpty()) {
            return connectionManager.getSessionConnection(dto.getConnectionId(), dto.getSessionId().trim(), convertToDTO(config), dbType);
        }
        return connectionManager.getConnection(dto.getConnectionId(), convertToDTO(config), dbType);
    }
    // @AI-End X5pH8 20261016 Claude Code

    @Override
    public void exportAsInsertSql(QueryDTO dto, String tableName, List<String> primaryKeys,
                                  HttpServletResponse response, String exportScope, Integer current, Integer size, Integer batchSize) {
        try {
            ConnectionConfig config = repository.findById(dto.getConnectionId())
                    .orElseThrow(() -> new RuntimeException("连接配置不存在"));
            
            DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
            
            if (dbType == DatabaseType.REDIS) {
                throw new RuntimeException("Redis不支持SQL导出");
            }
            
            // @AI-Begin Y6qI9 20261016 Claude Code
            Connection conn = getExportConnection(dto, config, dbType);
            // @AI-End Y6qI9 20261016 Claude Code

            String sql = dto.getSql().trim();
            // 移除末尾的分号
            if (sql.endsWith(";")) {
                sql = sql.substring(0, sql.length() - 1).trim();
            }

            response.setContentType("text/plain;charset=UTF-8");
            response.setHeader("Content-Disposition", "attachment; filename=export_insert.sql");
            
            PrintWriter writer = response.getWriter();
            
            // 获取列名（从第一页数据获取）
            final Set<String>[] columnsRef = new Set[]{null};
            final boolean[] isFirstBatch = {true};

            if ("CURRENT_PAGE".equalsIgnoreCase(exportScope) && current != null && size != null) {
                // 导出当前页
                QueryDTO pageDto = new QueryDTO();
                pageDto.setConnectionId(dto.getConnectionId());
                pageDto.setSql(dto.getSql());
                // @AI-Begin C0uM4 20261016 Claude Code
                // 透传页签会话 id：当前页导出的分页查询落在该页签的会话连接上
                pageDto.setSessionId(dto.getSessionId());
                // @AI-End C0uM4 20261016 Claude Code
                pageDto.setCurrent(current);
                pageDto.setSize(size);
                
                var result = queryService.executeQuery(pageDto);
                List<Map<String, Object>> records = result.getRecords();
                
                if (records.isEmpty()) {
                    writer.write("-- 查询结果为空\n");
                    writer.flush();
                    return;
                }
                
                // 获取列名并过滤掉rn列
                Set<String> allColumns = records.get(0).keySet();
                columnsRef[0] = new LinkedHashSet<>();
                for (String col : allColumns) {
                    if (!"rn".equalsIgnoreCase(col) && !"RN".equals(col)) {
                        columnsRef[0].add(col);
                    }
                }
                writeInsertStatements(writer, records, columnsRef[0], dbType, tableName);
            } else {
                // 导出所有数据（分批处理）
                executeQueryInBatches(conn, sql, batchSize != null ? batchSize : 10000, batch -> {
                    if (isFirstBatch[0]) {
                        if (batch.isEmpty()) {
                            writer.write("-- 查询结果为空\n");
                            writer.flush();
                            return;
                        }
                        // 获取列名并过滤掉rn列
                        Set<String> allColumns = batch.get(0).keySet();
                        columnsRef[0] = new LinkedHashSet<>();
                        for (String col : allColumns) {
                            if (!"rn".equalsIgnoreCase(col) && !"RN".equals(col)) {
                                columnsRef[0].add(col);
                            }
                        }
                        isFirstBatch[0] = false;
                    }
                    writeInsertStatements(writer, batch, columnsRef[0], dbType, tableName);
                    writer.flush(); // 每批刷新一次
                });
            }
            
            writer.flush();
        } catch (Exception e) {
            log.error("导出INSERT SQL失败", e);
            throw new RuntimeException("导出INSERT SQL失败: " + e.getMessage());
        }
    }
    
    /**
     * 写入INSERT语句
     * 使用 record.entrySet() 进行 key-value 配对，消除列顺序依赖，防止达梦等数据库的系统隐藏列导致列值错位
     */
    private void writeInsertStatements(PrintWriter writer, List<Map<String, Object>> records,
                                      Set<String> columns, DatabaseType dbType, String tableName) {
        // @AI-Begin K3mP8 20260715 Claude
        // 已知的数据库系统列名，需要在 INSERT 生成时过滤
        java.util.Set<String> systemCols = new java.util.HashSet<>();
        systemCols.add("RN");
        systemCols.add("ROWID");
        systemCols.add("ROWNUM");
        systemCols.add("ORA_ROWSCN");
        systemCols.add("TRXID");
        systemCols.add("ROW_ID");

        for (Map<String, Object> record : records) {
            // 使用 entrySet 进行 key-value 配对，确保列名和值原子绑定
            java.util.List<String> filteredCols = new java.util.ArrayList<>();
            java.util.List<String> filteredVals = new java.util.ArrayList<>();

            for (Map.Entry<String, Object> entry : record.entrySet()) {
                String col = entry.getKey();
                // 过滤数据库系统列
                if (systemCols.contains(col.toUpperCase())) {
                    continue;
                }
                filteredCols.add(quoteIdentifier(dbType, col));
                filteredVals.add(formatSqlValue(entry.getValue(), dbType));
            }

            writer.write("INSERT INTO ");
            writer.write(quoteIdentifier(dbType, tableName));
            writer.write(" (");

            // 写入列名
            for (int i = 0; i < filteredCols.size(); i++) {
                if (i > 0) writer.write(", ");
                writer.write(filteredCols.get(i));
            }

            writer.write(") VALUES (");

            // 写入值 — 与列名严格一一对应，由 entrySet 保证原子性
            for (int i = 0; i < filteredVals.size(); i++) {
                if (i > 0) writer.write(", ");
                writer.write(filteredVals.get(i));
            }

            writer.write(");\n");
        }
        // @AI-End K3mP8 20260715 Claude
    }
    
    @Override
    public void exportAsUpdateSql(QueryDTO dto, String tableName, List<String> primaryKeys, 
                                  HttpServletResponse response, String exportScope, Integer current, Integer size, Integer batchSize) {
        try {
            ConnectionConfig config = repository.findById(dto.getConnectionId())
                    .orElseThrow(() -> new RuntimeException("连接配置不存在"));
            
            DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
            
            if (dbType == DatabaseType.REDIS) {
                throw new RuntimeException("Redis不支持SQL导出");
            }
            
            // @AI-Begin Z7rJ1 20261016 Claude Code
            Connection conn = getExportConnection(dto, config, dbType);
            // @AI-End Z7rJ1 20261016 Claude Code

            String sql = dto.getSql().trim();
            // 移除末尾的分号
            if (sql.endsWith(";")) {
                sql = sql.substring(0, sql.length() - 1).trim();
            }

            response.setContentType("text/plain;charset=UTF-8");
            response.setHeader("Content-Disposition", "attachment; filename=export_update.sql");
            
            PrintWriter writer = response.getWriter();
            
            // 获取列名和主键
            final Set<String>[] columnsRef = new Set[]{null};
            final List<String>[] finalPrimaryKeys = new List[]{primaryKeys};
            final boolean[] isFirstBatch = {true};

            if ("CURRENT_PAGE".equalsIgnoreCase(exportScope) && current != null && size != null) {
                // 导出当前页
                QueryDTO pageDto = new QueryDTO();
                pageDto.setConnectionId(dto.getConnectionId());
                pageDto.setSql(dto.getSql());
                // @AI-Begin D1vN5 20261016 Claude Code
                // 透传页签会话 id：当前页导出的分页查询落在该页签的会话连接上
                pageDto.setSessionId(dto.getSessionId());
                // @AI-End D1vN5 20261016 Claude Code
                pageDto.setCurrent(current);
                pageDto.setSize(size);
                
                var result = queryService.executeQuery(pageDto);
                List<Map<String, Object>> records = result.getRecords();
                
                if (records.isEmpty()) {
                    writer.write("-- 查询结果为空\n");
                    writer.flush();
                    return;
                }
                
                // 获取列名并过滤掉rn列
                Set<String> allColumns = records.get(0).keySet();
                columnsRef[0] = new LinkedHashSet<>();
                for (String col : allColumns) {
                    if (!"rn".equalsIgnoreCase(col) && !"RN".equals(col)) {
                        columnsRef[0].add(col);
                    }
                }
                if (finalPrimaryKeys[0] == null || finalPrimaryKeys[0].isEmpty()) {
                    finalPrimaryKeys[0] = new ArrayList<>(columnsRef[0]);
                } else {
                    // 从主键列表中过滤掉rn列
                    List<String> filteredKeys = new ArrayList<>();
                    for (String key : finalPrimaryKeys[0]) {
                        if (!"rn".equalsIgnoreCase(key) && !"RN".equals(key)) {
                            filteredKeys.add(key);
                        }
                    }
                    finalPrimaryKeys[0] = filteredKeys;
                }
                writeUpdateStatements(writer, records, columnsRef[0], finalPrimaryKeys[0], dbType, tableName);
            } else {
                // 导出所有数据（分批处理）
                executeQueryInBatches(conn, sql, batchSize != null ? batchSize : 10000, batch -> {
                    if (isFirstBatch[0]) {
                        if (batch.isEmpty()) {
                            writer.write("-- 查询结果为空\n");
                            writer.flush();
                            return;
                        }
                        // 获取列名并过滤掉rn列
                        Set<String> allColumns = batch.get(0).keySet();
                        columnsRef[0] = new LinkedHashSet<>();
                        for (String col : allColumns) {
                            if (!"rn".equalsIgnoreCase(col) && !"RN".equals(col)) {
                                columnsRef[0].add(col);
                            }
                        }
                        if (finalPrimaryKeys[0] == null || finalPrimaryKeys[0].isEmpty()) {
                            finalPrimaryKeys[0] = new ArrayList<>(columnsRef[0]);
                        } else {
                            // 从主键列表中过滤掉rn列
                            List<String> filteredKeys = new ArrayList<>();
                            for (String key : finalPrimaryKeys[0]) {
                                if (!"rn".equalsIgnoreCase(key) && !"RN".equals(key)) {
                                    filteredKeys.add(key);
                                }
                            }
                            finalPrimaryKeys[0] = filteredKeys;
                        }
                        isFirstBatch[0] = false;
                    }
                    writeUpdateStatements(writer, batch, columnsRef[0], finalPrimaryKeys[0], dbType, tableName);
                    writer.flush(); // 每批刷新一次
                });
            }
            
            writer.flush();
        } catch (Exception e) {
            log.error("导出UPDATE SQL失败", e);
            throw new RuntimeException("导出UPDATE SQL失败: " + e.getMessage());
        }
    }
    
    /**
     * 写入UPDATE语句
     * columns 和 primaryKeys 参数已经过滤掉了rn列
     */
    private void writeUpdateStatements(PrintWriter writer, List<Map<String, Object>> records, 
                                      Set<String> columns, List<String> primaryKeys, DatabaseType dbType, String tableName) {
        for (Map<String, Object> record : records) {
            writer.write("UPDATE ");
            writer.write(quoteIdentifier(dbType, tableName));
            writer.write(" SET ");
            
            boolean first = true;
            for (String column : columns) {
                // 跳过主键列（主键不更新）
                if (primaryKeys.contains(column)) {
                    continue;
                }
                if (!first) writer.write(", ");
                writer.write(quoteIdentifier(dbType, column));
                writer.write(" = ");
                writer.write(formatSqlValue(record.get(column), dbType));
                first = false;
            }
            
            writer.write(" WHERE ");
            
            first = true;
            for (String key : primaryKeys) {
                if (!first) writer.write(" AND ");
                writer.write(quoteIdentifier(dbType, key));
                writer.write(" = ");
                writer.write(formatSqlValue(record.get(key), dbType));
                first = false;
            }
            
            writer.write(";\n");
        }
    }
    
    @Override
    public void exportAsExcel(QueryDTO dto, HttpServletResponse response, String exportScope, Integer current, Integer size, Integer batchSize) {
        try {
            ConnectionConfig config = repository.findById(dto.getConnectionId())
                    .orElseThrow(() -> new RuntimeException("连接配置不存在"));
            
            DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
            
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader("Content-Disposition", "attachment; filename=export.xlsx");
            
            // 使用 SXSSFWorkbook 进行流式写入，避免内存溢出
            // 在内存中只保留1000行，超过的行会写入临时文件
            try (SXSSFWorkbook workbook = new SXSSFWorkbook(1000)) {
                Sheet sheet = workbook.createSheet("查询结果");
                
                // 创建样式
                CellStyle headerStyle = workbook.createCellStyle();
                Font headerFont = workbook.createFont();
                headerFont.setBold(true);
                headerStyle.setFont(headerFont);
                headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
                headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
                
                final List<String>[] columnListRef = new List[]{null};
                final int[] rowNumRef = {1};
                final boolean[] isFirstBatch = {true};
                
                if (dbType == DatabaseType.REDIS) {
                    // Redis查询结果
                    if ("CURRENT_PAGE".equalsIgnoreCase(exportScope) && current != null && size != null) {
                        QueryDTO pageDto = new QueryDTO();
                        pageDto.setConnectionId(dto.getConnectionId());
                        pageDto.setSql(dto.getSql());
                        // @AI-Begin E2wO6 20261016 Claude Code
                        pageDto.setSessionId(dto.getSessionId());
                        // @AI-End E2wO6 20261016 Claude Code
                        pageDto.setCurrent(current);
                        pageDto.setSize(size);
                        var result = queryService.executeQuery(pageDto);
                        writeExcelData(sheet, result.getRecords(), headerStyle, columnListRef, rowNumRef, isFirstBatch);
                    } else {
                        var result = queryService.executeQuery(dto);
                        writeExcelData(sheet, result.getRecords(), headerStyle, columnListRef, rowNumRef, isFirstBatch);
                    }
                } else {
                    // @AI-Begin A8sK2 20261016 Claude Code
                    Connection conn = getExportConnection(dto, config, dbType);
                    // @AI-End A8sK2 20261016 Claude Code
                    
                    String sql = dto.getSql().trim();
                    // 移除末尾的分号
                    if (sql.endsWith(";")) {
                        sql = sql.substring(0, sql.length() - 1).trim();
                    }
                    
                    if ("CURRENT_PAGE".equalsIgnoreCase(exportScope) && current != null && size != null) {
                        // 导出当前页
                        QueryDTO pageDto = new QueryDTO();
                        pageDto.setConnectionId(dto.getConnectionId());
                        pageDto.setSql(dto.getSql());
                        // @AI-Begin F3xP7 20261016 Claude Code
                        pageDto.setSessionId(dto.getSessionId());
                        // @AI-End F3xP7 20261016 Claude Code
                        pageDto.setCurrent(current);
                        pageDto.setSize(size);
                        
                        var result = queryService.executeQuery(pageDto);
                        writeExcelData(sheet, result.getRecords(), headerStyle, columnListRef, rowNumRef, isFirstBatch);
                    } else {
                        // 导出所有数据（分批处理）
                        executeQueryInBatches(conn, sql, batchSize != null ? batchSize : 10000, batch -> {
                            writeExcelData(sheet, batch, headerStyle, columnListRef, rowNumRef, isFirstBatch);
                        });
                    }
                }
                
                // 自动调整列宽（只对前100行进行采样，避免性能问题）
                if (columnListRef[0] != null && !columnListRef[0].isEmpty()) {
                    for (int i = 0; i < columnListRef[0].size(); i++) {
                        sheet.setColumnWidth(i, 5000); // 设置默认列宽
                    }
                }
                
                workbook.write(response.getOutputStream());
                workbook.dispose(); // 清理临时文件
            }
        } catch (Exception e) {
            log.error("导出Excel失败", e);
            throw new RuntimeException("导出Excel失败: " + e.getMessage());
        }
    }
    
    /**
     * 写入Excel数据
     */
    private void writeExcelData(Sheet sheet, List<Map<String, Object>> records, CellStyle headerStyle,
                               List<String>[] columnListRef, int[] rowNumRef, boolean[] isFirstBatch) {
        if (records.isEmpty()) {
            if (isFirstBatch[0]) {
                Row headerRow = sheet.createRow(0);
                headerRow.createCell(0).setCellValue("查询结果为空");
            }
            return;
        }
        
        // 获取列名（从第一页数据获取）
        if (isFirstBatch[0]) {
            Set<String> columns = new LinkedHashSet<>();
            for (Map<String, Object> record : records) {
                columns.addAll(record.keySet());
            }
            columnListRef[0] = new ArrayList<>(columns);
            
            // 创建表头
            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < columnListRef[0].size(); i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(columnListRef[0].get(i));
                cell.setCellStyle(headerStyle);
            }
            
            isFirstBatch[0] = false;
            rowNumRef[0] = 1;
        }
        
        // 填充数据
        for (Map<String, Object> record : records) {
            Row row = sheet.createRow(rowNumRef[0]++);
            for (int i = 0; i < columnListRef[0].size(); i++) {
                Cell cell = row.createCell(i);
                Object value = record.get(columnListRef[0].get(i));
                setCellValue(cell, value);
            }
        }
    }
    
    @Override
    public void exportAsJson(QueryDTO dto, HttpServletResponse response, String exportScope, Integer current, Integer size, Integer batchSize) {
        try {
            ConnectionConfig config = repository.findById(dto.getConnectionId())
                    .orElseThrow(() -> new RuntimeException("连接配置不存在"));
            
            DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
            
            response.setContentType("application/json;charset=UTF-8");
            response.setHeader("Content-Disposition", "attachment; filename=export.json");
            
            PrintWriter writer = response.getWriter();
            final boolean[] isFirstItem = {true};
            
            writer.write("[\n");
            
            if (dbType == DatabaseType.REDIS) {
                // Redis查询结果
                if ("CURRENT_PAGE".equalsIgnoreCase(exportScope) && current != null && size != null) {
                    QueryDTO pageDto = new QueryDTO();
                    pageDto.setConnectionId(dto.getConnectionId());
                    pageDto.setSql(dto.getSql());
                    // @AI-Begin G4yQ8 20261016 Claude Code
                    pageDto.setSessionId(dto.getSessionId());
                    // @AI-End G4yQ8 20261016 Claude Code
                    pageDto.setCurrent(current);
                    pageDto.setSize(size);
                    var result = queryService.executeQuery(pageDto);
                    writeJsonRecords(writer, result.getRecords(), isFirstItem);
                } else {
                    var result = queryService.executeQuery(dto);
                    writeJsonRecords(writer, result.getRecords(), isFirstItem);
                }
            } else {
                // @AI-Begin B9tL3 20261016 Claude Code
                Connection conn = getExportConnection(dto, config, dbType);
                // @AI-End B9tL3 20261016 Claude Code
                
                String sql = dto.getSql().trim();
                // 移除末尾的分号
                if (sql.endsWith(";")) {
                    sql = sql.substring(0, sql.length() - 1).trim();
                }
                
                if ("CURRENT_PAGE".equalsIgnoreCase(exportScope) && current != null && size != null) {
                    // 导出当前页
                    QueryDTO pageDto = new QueryDTO();
                    pageDto.setConnectionId(dto.getConnectionId());
                    pageDto.setSql(dto.getSql());
                    // @AI-Begin H5zR9 20261016 Claude Code
                    pageDto.setSessionId(dto.getSessionId());
                    // @AI-End H5zR9 20261016 Claude Code
                    pageDto.setCurrent(current);
                    pageDto.setSize(size);
                    
                    var result = queryService.executeQuery(pageDto);
                    writeJsonRecords(writer, result.getRecords(), isFirstItem);
                } else {
                    // 导出所有数据（分批处理）
                    executeQueryInBatches(conn, sql, batchSize != null ? batchSize : 10000, batch -> {
                        writeJsonRecords(writer, batch, isFirstItem);
                        writer.flush(); // 每批刷新一次
                    });
                }
            }
            
            writer.write("\n]");
            writer.flush();
        } catch (Exception e) {
            log.error("导出JSON失败", e);
            throw new RuntimeException("导出JSON失败: " + e.getMessage());
        }
    }
    
    /**
     * 写入JSON记录
     */
    private void writeJsonRecords(PrintWriter writer, List<Map<String, Object>> records, boolean[] isFirstItem) {
        try {
            for (Map<String, Object> record : records) {
                if (!isFirstItem[0]) {
                    writer.write(",\n");
                }
                String json = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(record);
                // 添加缩进
                String indented = "  " + json.replace("\n", "\n  ");
                writer.write(indented);
                isFirstItem[0] = false;
            }
        } catch (Exception e) {
            log.error("写入JSON记录失败", e);
            throw new RuntimeException("写入JSON记录失败: " + e.getMessage());
        }
    }
    
    /**
     * 执行查询获取所有数据（不分页）
     */
    private List<Map<String, Object>> executeQueryAll(Connection conn, String sql) throws SQLException {
        List<Map<String, Object>> records = new ArrayList<>();
        
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            
            ResultSetMetaData metaData = rs.getMetaData();
            int columnCount = metaData.getColumnCount();
            
            while (rs.next()) {
                Map<String, Object> record = new LinkedHashMap<>();
                for (int i = 1; i <= columnCount; i++) {
                    String columnName = metaData.getColumnLabel(i);
                    Object value = rs.getObject(i);
                    record.put(columnName, value);
                }
                records.add(record);
            }
        }

        // @AI-Begin Ex8Mk 20260625 Claude
        maskingService.mask(records, getCurrentRole());
        // @AI-End Ex8Mk 20260625 Claude
        return records;
    }

    /**
     * 分批查询数据（用于大数据量导出）
     */
    private void executeQueryInBatches(Connection conn, String sql, int batchSize, 
                                       BatchProcessor processor) throws SQLException {
        int currentPage = 1;
        boolean hasMore = true;
        
        while (hasMore) {
            String pageSql = buildPageSql(sql, currentPage, batchSize, conn);
            List<Map<String, Object>> batch = new ArrayList<>();
            
            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery(pageSql)) {
                
                ResultSetMetaData metaData = rs.getMetaData();
                int columnCount = metaData.getColumnCount();
                
                while (rs.next()) {
                    Map<String, Object> record = new LinkedHashMap<>();
                    for (int i = 1; i <= columnCount; i++) {
                        String columnName = metaData.getColumnLabel(i);
                        Object value = rs.getObject(i);
                        record.put(columnName, value);
                    }
                    batch.add(record);
                }
                
                if (batch.isEmpty()) {
                    hasMore = false;
                } else {
                    // @AI-Begin Ex9Mk 20260625 Claude
                    maskingService.mask(batch, getCurrentRole());
                    // @AI-End Ex9Mk 20260625 Claude
                    processor.process(batch);
                    hasMore = batch.size() == batchSize; // 如果返回的数据少于批次大小，说明没有更多数据了
                    currentPage++;
                }
            }
        }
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
        // @AI-Begin PgBp1 20260721 Claude
        } else if (dbProductName.contains("postgres")) {
            // PostgreSQL 原生支持 LIMIT/OFFSET
            int offset = (current - 1) * size;
            return sql + " LIMIT " + size + " OFFSET " + offset;
        // @AI-End PgBp1 20260721 Claude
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
    
    /**
     * 分批处理接口
     */
    @FunctionalInterface
    private interface BatchProcessor {
        void process(List<Map<String, Object>> batch) throws SQLException;
    }
    
    /**
     * 格式化SQL值
     */
    private String formatSqlValue(Object value, DatabaseType dbType) {
        if (value == null) {
            return "NULL";
        }
        
        if (value instanceof String) {
            String str = (String) value;
            // 转义单引号
            str = str.replace("'", "''");
            return "'" + str + "'";
        }
        
        if (value instanceof Number) {
            return value.toString();
        }
        
        if (value instanceof Boolean) {
            // @AI-Begin PgBs1 20260721 Claude
            // PostgreSQL 的 boolean 列不接受 1/0 整型字面量，需输出 TRUE/FALSE
            if (dbType == DatabaseType.POSTGRESQL) {
                return ((Boolean) value) ? "TRUE" : "FALSE";
            }
            // @AI-End PgBs1 20260721 Claude
            return ((Boolean) value) ? "1" : "0";
        }
        
        // 处理所有日期时间类型
        java.text.SimpleDateFormat sdfDateTime = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        java.text.SimpleDateFormat sdfDate = new java.text.SimpleDateFormat("yyyy-MM-dd");
        java.text.SimpleDateFormat sdfTime = new java.text.SimpleDateFormat("HH:mm:ss");
        
        String dateStr = null;
        String dateFormat = null;
        
        if (value instanceof java.sql.Timestamp) {
            java.sql.Timestamp ts = (java.sql.Timestamp) value;
            dateStr = sdfDateTime.format(ts);
            dateFormat = "YYYY-MM-DD HH24:MI:SS";
        } else if (value instanceof java.sql.Date) {
            java.sql.Date date = (java.sql.Date) value;
            dateStr = sdfDate.format(date);
            dateFormat = "YYYY-MM-DD";
        } else if (value instanceof java.sql.Time) {
            java.sql.Time time = (java.sql.Time) value;
            dateStr = sdfTime.format(time);
            dateFormat = "HH24:MI:SS";
        } else if (value instanceof java.util.Date) {
            java.util.Date date = (java.util.Date) value;
            dateStr = sdfDateTime.format(date);
            dateFormat = "YYYY-MM-DD HH24:MI:SS";
        }
        
        // 如果是日期类型，根据数据库类型格式化
        if (dateStr != null && dateFormat != null) {
            if (dbType == DatabaseType.ORACLE || dbType == DatabaseType.DM) {
                // Oracle和DM使用TO_DATE函数
                return "TO_DATE('" + dateStr + "', '" + dateFormat + "')";
            } else {
                // MySQL和GaussDB使用字符串格式
                return "'" + dateStr + "'";
            }
        }
        
        // 其他类型转为字符串
        String str = value.toString();
        str = str.replace("'", "''");
        return "'" + str + "'";
    }
    
    /**
     * 引用标识符（表名、列名）
     * 不添加引号，直接返回标识符
     */
    private String quoteIdentifier(DatabaseType dbType, String identifier) {
        if (identifier == null) {
            return "";
        }
        // 移除所有引号（双引号、单引号、反引号）
        return identifier.replace("\"", "").replace("'", "").replace("`", "");
    }
    
    /**
     * 设置Excel单元格值
     */
    private void setCellValue(Cell cell, Object value) {
        if (value == null) {
            cell.setCellValue("");
        } else if (value instanceof Number) {
            if (value instanceof Double || value instanceof Float) {
                cell.setCellValue(((Number) value).doubleValue());
            } else {
                cell.setCellValue(((Number) value).longValue());
            }
        } else if (value instanceof Boolean) {
            cell.setCellValue((Boolean) value);
        } else if (value instanceof java.util.Date) {
            cell.setCellValue((java.util.Date) value);
        } else {
            cell.setCellValue(value.toString());
        }
    }
    
    /**
     * 转换ConnectionConfig为DTO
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
        // @AI-Begin Xt9Ra 20261009 Claude Code
        // 该 DTO 会被用于建立物理连接：Oracle 的连接方式与登录身份必须带上，
        // 否则 buildJdbcUrl 会把 SERVICE_NAME 兜底成 SID，SYSDBA 也会退化为普通登录。
        dto.setConnectType(config.getConnectType());
        dto.setOracleLoginRole(config.getOracleLoginRole());
        // @AI-End Xt9Ra 20261009 Claude Code
        return dto;
    }
    
    @Override
    public void exportStatisticsQueryAsExcel(java.util.List<Long> connectionIds, String sql,
                                            HttpServletResponse response, Integer pageSize, Integer maxRows) {
        try {
            if (connectionIds == null || connectionIds.isEmpty()) {
                throw new RuntimeException("连接ID列表不能为空");
            }
            
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader("Content-Disposition", "attachment; filename=statistics_query_export.xlsx");
            
            // 使用 SXSSFWorkbook 进行流式写入，避免内存溢出
            try (SXSSFWorkbook workbook = new SXSSFWorkbook(1000)) {
                Sheet sheet = workbook.createSheet("统计查询结果");
                
                // 创建样式
                CellStyle headerStyle = workbook.createCellStyle();
                Font headerFont = workbook.createFont();
                headerFont.setBold(true);
                headerStyle.setFont(headerFont);
                headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
                headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
                
                final List<String>[] columnListRef = new List[]{null};
                final int[] rowNumRef = {1}; // 从1开始，0是表头
                final boolean[] isFirstBatch = {true};
                
                // 查询所有连接配置
                List<ConnectionConfig> configs = repository.findAllById(connectionIds);
                
                // 遍历每个数据源，分页查询并写入Excel
                for (ConnectionConfig config : configs) {
                    DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
                    
                    if (dbType == DatabaseType.REDIS) {
                        log.warn("跳过Redis数据源: {}", config.getName());
                        continue;
                    }
                    
                    Connection conn = null;
                    try {
                        conn = connectionManager.getConnection(config.getId(), convertToDTO(config), dbType);
                        
                        // 替换动态参数
                        String processedSql = replaceDynamicParams(sql, config);
                        processedSql = removeComments(processedSql);
                        if (processedSql.endsWith(";")) {
                            processedSql = processedSql.substring(0, processedSql.length() - 1).trim();
                        }
                        
                        if (!processedSql.toLowerCase().trim().startsWith("select")) {
                            log.warn("数据源 {} 的SQL不是SELECT语句，跳过", config.getName());
                            continue;
                        }
                        
                        // 获取总记录数
                        long total = getTotalCount(conn, processedSql);
                        if (total == 0) {
                            log.info("数据源 {} 没有数据，跳过", config.getName());
                            continue;
                        }
                        
                        // 计算总页数
                        int totalPages = (int) Math.ceil((double) total / pageSize);
                        int processedRows = 0;
                        
                        // 分页查询并写入
                        for (int page = 1; page <= totalPages; page++) {
                            if (maxRows != null && processedRows >= maxRows) {
                                break;
                            }
                            
                            String pageSql = buildPageSql(processedSql, page, pageSize, conn);
                            List<Map<String, Object>> records = executePageQuery(conn, pageSql);
                            
                            int actualPageSize = records.size();
                            if (maxRows != null && processedRows + actualPageSize > maxRows) {
                                int remainingRows = maxRows - processedRows;
                                records = records.subList(0, remainingRows);
                                actualPageSize = records.size();
                            }
                            
                            processedRows += actualPageSize;
                            
                            // 添加数据源列
                            List<Map<String, Object>> recordsWithSource = new ArrayList<>();
                            for (Map<String, Object> record : records) {
                                Map<String, Object> recordWithSource = new LinkedHashMap<>();
                                recordWithSource.put("_dataSource", config.getName());
                                recordWithSource.putAll(record);
                                recordsWithSource.add(recordWithSource);
                            }
                            
                            writeExcelData(sheet, recordsWithSource, headerStyle, columnListRef, rowNumRef, isFirstBatch);
                            
                            if (maxRows != null && processedRows >= maxRows) {
                                break;
                            }
                        }
                    } finally {
                        if (conn != null) {
                            try {
                                conn.close();
                            } catch (SQLException e) {
                                log.error("关闭连接失败: {}", config.getName(), e);
                            }
                        }
                    }
                }
                
                // 设置列宽
                if (columnListRef[0] != null && !columnListRef[0].isEmpty()) {
                    for (int i = 0; i < columnListRef[0].size(); i++) {
                        sheet.setColumnWidth(i, 5000);
                    }
                }
                
                workbook.write(response.getOutputStream());
                workbook.dispose();
            }
        } catch (Exception e) {
            log.error("导出统计查询Excel失败", e);
            throw new RuntimeException("导出Excel失败: " + e.getMessage());
        }
    }
    
    @Override
    public void exportStatisticsQueryAsInsertSql(java.util.List<Long> connectionIds, String sql, String tableName,
                                                HttpServletResponse response, Integer pageSize, Integer maxRows) {
        try {
            if (connectionIds == null || connectionIds.isEmpty()) {
                throw new RuntimeException("连接ID列表不能为空");
            }
            
            response.setContentType("text/plain;charset=UTF-8");
            response.setHeader("Content-Disposition", "attachment; filename=statistics_query_export.sql");
            
            PrintWriter writer = response.getWriter();
            
            // 查询所有连接配置
            List<ConnectionConfig> configs = repository.findAllById(connectionIds);
            
            final Set<String>[] columnsRef = new Set[]{null};
            
            // 遍历每个数据源，分页查询并写入INSERT语句
            for (ConnectionConfig config : configs) {
                DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
                
                if (dbType == DatabaseType.REDIS) {
                    log.warn("跳过Redis数据源: {}", config.getName());
                    continue;
                }
                
                Connection conn = null;
                try {
                    conn = connectionManager.getConnection(config.getId(), convertToDTO(config), dbType);
                    
                    // 替换动态参数
                    String processedSql = replaceDynamicParams(sql, config);
                    processedSql = removeComments(processedSql);
                    if (processedSql.endsWith(";")) {
                        processedSql = processedSql.substring(0, processedSql.length() - 1).trim();
                    }
                    
                    if (!processedSql.toLowerCase().trim().startsWith("select")) {
                        log.warn("数据源 {} 的SQL不是SELECT语句，跳过", config.getName());
                        continue;
                    }
                    
                    // 写入注释
                    writer.write("-- 数据源: " + config.getName() + " (ID: " + config.getId() + ")\n");
                    writer.flush();
                    
                    // 获取总记录数
                    long total = getTotalCount(conn, processedSql);
                    if (total == 0) {
                        writer.write("-- 查询结果为空\n\n");
                        writer.flush();
                        continue;
                    }
                    
                    // 计算总页数
                    int totalPages = (int) Math.ceil((double) total / pageSize);
                    int processedRows = 0;
                    
                    // 分页查询并写入INSERT语句
                    for (int page = 1; page <= totalPages; page++) {
                        if (maxRows != null && processedRows >= maxRows) {
                            break;
                        }
                        
                        String pageSql = buildPageSql(processedSql, page, pageSize, conn);
                        List<Map<String, Object>> records = executePageQuery(conn, pageSql);
                        
                        int actualPageSize = records.size();
                        if (maxRows != null && processedRows + actualPageSize > maxRows) {
                            int remainingRows = maxRows - processedRows;
                            records = records.subList(0, remainingRows);
                            actualPageSize = records.size();
                        }
                        
                        processedRows += actualPageSize;
                        
                        // 获取列名（从第一条记录获取）
                        if (columnsRef[0] == null && !records.isEmpty()) {
                            Set<String> allColumns = records.get(0).keySet();
                            columnsRef[0] = new LinkedHashSet<>();
                            for (String col : allColumns) {
                                if (!"rn".equalsIgnoreCase(col) && !"RN".equals(col)) {
                                    columnsRef[0].add(col);
                                }
                            }
                        }
                        
                        // 写入INSERT语句
                        if (columnsRef[0] != null && !columnsRef[0].isEmpty()) {
                            writeInsertStatements(writer, records, columnsRef[0], dbType, tableName);
                            writer.flush();
                        }
                        
                        if (maxRows != null && processedRows >= maxRows) {
                            break;
                        }
                    }
                    
                    writer.write("\n");
                    writer.flush();
                    
                } finally {
                    if (conn != null) {
                        try {
                            conn.close();
                        } catch (SQLException e) {
                            log.error("关闭连接失败: {}", config.getName(), e);
                        }
                    }
                }
            }
            
            writer.flush();
        } catch (Exception e) {
            log.error("导出统计查询INSERT SQL失败", e);
            throw new RuntimeException("导出INSERT SQL失败: " + e.getMessage());
        }
    }
    
    /**
     * 获取总记录数（复用StatisticsQueryServiceImpl的逻辑）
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
     * 执行分页查询（复用StatisticsQueryServiceImpl的逻辑）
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

        // @AI-Begin Ea1Mk 20260625 Claude
        maskingService.mask(records, getCurrentRole());
        // @AI-End Ea1Mk 20260625 Claude
        return records;
    }

    // @AI-Begin Eb2Mk 20260625 Claude
    /**
     * 获取当前用户角色（取 ROLE_ 前缀的权限并去前缀），用于导出脱敏。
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
    // @AI-End Eb2Mk 20260625 Claude

    /**
     * 转换ResultSet中的值（复用StatisticsQueryServiceImpl的逻辑）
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
     * 替换动态参数（复用StatisticsQueryServiceImpl的逻辑）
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
                new com.fasterxml.jackson.core.type.TypeReference<Map<String, String>>() {}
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
                
                String placeholder = "${" + paramName + "}";
                result = result.replace(placeholder, paramValue);
            }
            
            return result;
        } catch (Exception e) {
            log.warn("替换动态参数失败: {}", e.getMessage());
            return sql;
        }
    }
    
    /**
     * 移除注释（复用StatisticsQueryServiceImpl的逻辑）
     */
    private String removeComments(String sql) {
        if (sql == null || sql.isEmpty()) {
            return sql;
        }
        
        StringBuilder result = new StringBuilder();
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;
        boolean inBlockComment = false;
        boolean inLineComment = false;
        
        for (int i = 0; i < sql.length(); i++) {
            char c = sql.charAt(i);
            char nextChar = (i + 1 < sql.length()) ? sql.charAt(i + 1) : '\0';
            
            // 处理引号
            if (!inBlockComment && !inLineComment) {
                if (c == '\'' && !inDoubleQuote) {
                    inSingleQuote = !inSingleQuote;
                    result.append(c);
                    continue;
                }
                if (c == '"' && !inSingleQuote) {
                    inDoubleQuote = !inDoubleQuote;
                    result.append(c);
                    continue;
                }
            }
            
            // 在引号内，保留所有字符
            if (inSingleQuote || inDoubleQuote) {
                result.append(c);
                continue;
            }
            
            // 处理单行注释
            if (!inSingleQuote && !inDoubleQuote && !inBlockComment && !inLineComment && c == '-' && nextChar == '-') {
                inLineComment = true;
                i++; // 跳过第二个 '-'
                continue;
            }
            
            if (inLineComment) {
                if (c == '\n') {
                    inLineComment = false;
                    result.append(c);
                }
                continue;
            }
            
            // 处理块注释
            if (!inSingleQuote && !inDoubleQuote && !inBlockComment && !inLineComment && c == '/' && nextChar == '*') {
                inBlockComment = true;
                i++; // 跳过 '*'
                continue;
            }
            
            if (inBlockComment) {
                if (c == '*' && nextChar == '/') {
                    inBlockComment = false;
                    i++; // 跳过 '/'
                }
                continue;
            }
            
            result.append(c);
        }
        
        return result.toString();
    }
}

