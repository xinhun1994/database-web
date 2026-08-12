package com.database.service.impl;

import com.database.dto.ConnectionDTO;
import com.database.enums.DatabaseType;
import com.database.model.ConnectionConfig;
import com.database.model.ExportTask;
import com.database.repository.ConnectionConfigRepository;
import com.database.repository.ExportTaskRepository;
import com.database.service.ConnectionService;
import com.database.service.MaskingService;
import com.database.service.SystemSettingsService;
import com.database.util.ConnectionManager;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// @AI-Begin Et4Ex 20260625 Claude
/**
 * 导出任务异步执行器：预统计行数 → 超限走审批 → 流式分批写文件（避免 OOM）。
 * 同步核心 {@link #execute(Long)} 便于单测；{@link #run(Long)} 仅做 @Async 边界。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ExportTaskExecutor {

    private static final String EXPORT_DIR = "./data/exports";
    private static final int BATCH_SIZE = 5000;
    private static final long DEFAULT_MAX_ROWS = 100000L;

    private final ExportTaskRepository repository;
    private final ConnectionConfigRepository connectionRepository;
    private final ConnectionService connectionService;
    private final ConnectionManager connectionManager;
    private final SystemSettingsService systemSettingsService;
    private final MaskingService maskingService;
    private final ObjectMapper objectMapper;

    @Async("exportExecutor")
    public void run(Long taskId) {
        execute(taskId);
    }

    /**
     * 同步执行任务全过程，做状态机流转。
     */
    void execute(Long taskId) {
        ExportTask task = repository.findById(taskId).orElse(null);
        if (task == null) {
            return;
        }
        try {
            task.setStatus("RUNNING");
            repository.save(task);

            long maxRows = systemSettingsService.getLong("export_max_rows", DEFAULT_MAX_ROWS);
            task.setRowLimit(maxRows);
            long count = countRows(task);
            task.setRowCount(count);

            if (count > maxRows && !Boolean.TRUE.equals(task.getApproved())) {
                task.setStatus("NEED_APPROVAL");
                repository.save(task);
                return;
            }

            String path = streamExportToFile(task);
            task.setFilePath(path);
            task.setStatus("SUCCESS");
            task.setFinishTime(LocalDateTime.now());
            repository.save(task);
        } catch (Exception e) {
            log.error("导出任务执行失败: taskId={}", taskId, e);
            task.setStatus("FAILED");
            task.setErrorMsg(e.getMessage());
            task.setFinishTime(LocalDateTime.now());
            repository.save(task);
        }
    }

    /**
     * 预统计影响行数（COUNT 包裹原 SQL）。
     */
    protected long countRows(ExportTask task) throws Exception {
        ConnectionConfig config = connectionRepository.findById(task.getConnectionId())
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        ConnectionDTO dto = connectionService.convertEntityToDto(config);
        Connection conn = connectionManager.getConnection(task.getConnectionId(), dto, dbType);
        String countSql = "SELECT COUNT(*) FROM (" + stripTrailingSemicolon(task.getSql()) + ") t";
        try (Statement stmt = connectionManager.createStatementWithTimeout(conn, dbType);
             ResultSet rs = stmt.executeQuery(countSql)) {
            return rs.next() ? rs.getLong(1) : 0L;
        }
    }

    /**
     * 流式分批读取并写文件，按 format 分发：EXCEL 写 xlsx，其余写 JSON。
     */
    protected String streamExportToFile(ExportTask task) throws Exception {
        // @AI-Begin ET011 20260626 Claude
        String fmt = task.getFormat() == null ? "JSON" : task.getFormat().toUpperCase();
        switch (fmt) {
            case "EXCEL": return streamExportToExcel(task);
            case "INSERT": return streamExportToSql(task, false);
            case "UPDATE": return streamExportToSql(task, true);
            default: return streamExportToJson(task);
        }
        // @AI-End ET011 20260626 Claude
    }

    private String streamExportToJson(ExportTask task) throws Exception {
        ConnectionConfig config = connectionRepository.findById(task.getConnectionId())
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        ConnectionDTO dto = connectionService.convertEntityToDto(config);
        Connection conn = connectionManager.getConnection(task.getConnectionId(), dto, dbType);

        File dir = new File(EXPORT_DIR);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new RuntimeException("无法创建导出目录: " + dir.getAbsolutePath());
        }
        String path = Paths.get(EXPORT_DIR, "export_" + task.getId() + ".json").toString();
        String baseSql = stripTrailingSemicolon(task.getSql());

        try (BufferedWriter writer = new BufferedWriter(new FileWriter(path))) {
            writer.write("[");
            boolean[] first = {true};
            int page = 1;
            boolean hasMore = true;
            while (hasMore) {
                List<Map<String, Object>> batch = fetchPage(conn, baseSql, page, BATCH_SIZE, dbType);
                if (batch.isEmpty()) break;
                maskingService.mask(batch, currentRoleSnapshot(task));
                for (Map<String, Object> row : batch) {
                    if (!first[0]) writer.write(",");
                    writer.write(objectMapper.writeValueAsString(row));
                    first[0] = false;
                }
                hasMore = batch.size() == BATCH_SIZE;
                page++;
            }
            writer.write("]");
        }
        return path;
    }

    // @AI-Begin ET012 20260626 Claude
    private String streamExportToExcel(ExportTask task) throws Exception {
        ConnectionConfig config = connectionRepository.findById(task.getConnectionId())
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        ConnectionDTO dto = connectionService.convertEntityToDto(config);
        Connection conn = connectionManager.getConnection(task.getConnectionId(), dto, dbType);

        File dir = new File(EXPORT_DIR);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new RuntimeException("无法创建导出目录: " + dir.getAbsolutePath());
        }
        String path = Paths.get(EXPORT_DIR, "export_" + task.getId() + ".xlsx").toString();
        String baseSql = stripTrailingSemicolon(task.getSql());

        // SXSSFWorkbook 内存只保留 1000 行，其余写临时文件，避免 OOM
        try (SXSSFWorkbook workbook = new SXSSFWorkbook(1000)) {
            Sheet sheet = workbook.createSheet("查询结果");

            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            int[] rowNum = {0};
            String[] headers = null;
            int page = 1;
            boolean hasMore = true;

            while (hasMore) {
                List<Map<String, Object>> batch = fetchPage(conn, baseSql, page, BATCH_SIZE, dbType);
                if (batch.isEmpty()) break;
                maskingService.mask(batch, currentRoleSnapshot(task));

                if (headers == null && !batch.isEmpty()) {
                    headers = batch.get(0).keySet().toArray(new String[0]);
                    Row headerRow = sheet.createRow(rowNum[0]++);
                    for (int i = 0; i < headers.length; i++) {
                        Cell cell = headerRow.createCell(i);
                        cell.setCellValue(headers[i]);
                        cell.setCellStyle(headerStyle);
                    }
                }

                for (Map<String, Object> row : batch) {
                    Row dataRow = sheet.createRow(rowNum[0]++);
                    int col = 0;
                    for (Object val : row.values()) {
                        Cell cell = dataRow.createCell(col++);
                        if (val == null) {
                            cell.setCellValue("");
                        } else {
                            cell.setCellValue(String.valueOf(val));
                        }
                    }
                }
                hasMore = batch.size() == BATCH_SIZE;
                page++;
            }

            try (FileOutputStream fos = new FileOutputStream(path)) {
                workbook.write(fos);
            }
            workbook.dispose(); // 清理 SXSSFWorkbook 临时文件
        }
        return path;
    }
    // @AI-End ET012 20260626 Claude

    private List<Map<String, Object>> fetchPage(Connection conn, String sql, int page, int size,
                                                DatabaseType dbType) throws Exception {
        String pageSql = sql + " LIMIT " + size + " OFFSET " + ((page - 1) * size);
        java.util.List<Map<String, Object>> records = new java.util.ArrayList<>();
        try (Statement stmt = connectionManager.createStatementWithTimeout(conn, dbType);
             ResultSet rs = stmt.executeQuery(pageSql)) {
            ResultSetMetaData meta = rs.getMetaData();
            int cols = meta.getColumnCount();
            while (rs.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= cols; i++) {
                    Object v = rs.getObject(i);
                    row.put(meta.getColumnLabel(i), v == null ? null : String.valueOf(v));
                }
                records.add(row);
            }
        }
        return records;
    }

    /**
     * 导出任务在后台线程执行，无安全上下文，按提交者角色脱敏需另行携带；此处以最严格（无角色）处理。
     */
    private String currentRoleSnapshot(ExportTask task) {
        return null;
    }

    // @AI-Begin ET017 20260626 Claude
    /**
     * 流式写 INSERT / UPDATE SQL 文件，复用同步导出的 formatSqlValue/quoteIdentifier 逻辑。
     */
    private String streamExportToSql(ExportTask task, boolean isUpdate) throws Exception {
        ConnectionConfig config = connectionRepository.findById(task.getConnectionId())
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        ConnectionDTO dto = connectionService.convertEntityToDto(config);
        Connection conn = connectionManager.getConnection(task.getConnectionId(), dto, dbType);

        File dir = new File(EXPORT_DIR);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new RuntimeException("无法创建导出目录: " + dir.getAbsolutePath());
        }

        String suffix = isUpdate ? "_update.sql" : "_insert.sql";
        String path = Paths.get(EXPORT_DIR, "export_" + task.getId() + suffix).toString();
        String tableName = task.getTableName() != null ? task.getTableName() : "unknown_table";
        Set<String> pkSet = new LinkedHashSet<>();
        if (isUpdate && task.getPrimaryKeys() != null && !task.getPrimaryKeys().isBlank()) {
            pkSet.addAll(Arrays.asList(task.getPrimaryKeys().split(",")));
        }
        String baseSql = stripTrailingSemicolon(task.getSql());

        try (PrintWriter writer = new PrintWriter(new BufferedWriter(new FileWriter(path)))) {
            int page = 1;
            boolean hasMore = true;
            boolean[] headerDone = {false};
            Set<String>[] columnsRef = new Set[]{null};

            while (hasMore) {
                List<Map<String, Object>> batch = fetchPage(conn, baseSql, page, BATCH_SIZE, dbType);
                if (batch.isEmpty()) break;
                maskingService.mask(batch, currentRoleSnapshot(task));

                if (!headerDone[0]) {
                    Set<String> cols = new LinkedHashSet<>();
                    for (String col : batch.get(0).keySet()) {
                        if (!"rn".equalsIgnoreCase(col)) cols.add(col);
                    }
                    columnsRef[0] = cols;
                    headerDone[0] = true;
                }

                for (Map<String, Object> row : batch) {
                    if (isUpdate) {
                        writeUpdateStatement(writer, row, columnsRef[0], pkSet, dbType, tableName);
                    } else {
                        writeInsertStatement(writer, row, columnsRef[0], dbType, tableName);
                    }
                }
                hasMore = batch.size() == BATCH_SIZE;
                page++;
            }
        }
        return path;
    }

    // @AI-Begin M7nR3 20260715 Claude
    // 使用 entrySet 进行 key-value 配对，消除列顺序依赖，防止达梦等数据库的系统隐藏列导致列值错位
    private void writeInsertStatement(PrintWriter w, Map<String, Object> row,
                                      Set<String> columns, DatabaseType dbType, String tableName) {
        // 已知的数据库系统列名
        java.util.Set<String> systemCols = new java.util.HashSet<>();
        systemCols.add("RN");
        systemCols.add("ROWID");
        systemCols.add("ROWNUM");
        systemCols.add("ORA_ROWSCN");
        systemCols.add("TRXID");
        systemCols.add("ROW_ID");

        // 从 entrySet 收集列名和值，保证 key-value 原子绑定
        java.util.List<String> filteredCols = new java.util.ArrayList<>();
        java.util.List<String> filteredVals = new java.util.ArrayList<>();

        for (Map.Entry<String, Object> entry : row.entrySet()) {
            String col = entry.getKey();
            // 过滤数据库系统列
            if (systemCols.contains(col.toUpperCase())) {
                continue;
            }
            filteredCols.add(quoteId(dbType, col));
            filteredVals.add(fmtVal(entry.getValue(), dbType));
        }

        w.write("INSERT INTO " + quoteId(dbType, tableName) + " (");

        // 写入列名
        for (int i = 0; i < filteredCols.size(); i++) {
            if (i > 0) w.write(", ");
            w.write(filteredCols.get(i));
        }

        w.write(") VALUES (");

        // 写入值 — 与列名严格一一对应
        for (int i = 0; i < filteredVals.size(); i++) {
            if (i > 0) w.write(", ");
            w.write(filteredVals.get(i));
        }

        w.write(");\n");
    }
    // @AI-End M7nR3 20260715 Claude

    private void writeUpdateStatement(PrintWriter w, Map<String, Object> row,
                                      Set<String> columns, Set<String> pks,
                                      DatabaseType dbType, String tableName) {
        w.write("UPDATE " + quoteId(dbType, tableName) + " SET ");
        boolean first = true;
        for (String col : columns) {
            if (pks.contains(col)) continue;
            if (!first) w.write(", ");
            w.write(quoteId(dbType, col) + " = " + fmtVal(row.get(col), dbType));
            first = false;
        }
        if (!pks.isEmpty()) {
            w.write(" WHERE ");
            first = true;
            for (String pk : pks) {
                if (!first) w.write(" AND ");
                w.write(quoteId(dbType, pk) + " = " + fmtVal(row.get(pk), dbType));
                first = false;
            }
        }
        w.write(";\n");
    }

    private String fmtVal(Object value, DatabaseType dbType) {
        if (value == null) return "NULL";
        if (value instanceof Number) return value.toString();
        // @AI-Begin PgBs2 20260721 Claude
        if (value instanceof Boolean) {
            // PostgreSQL 的 boolean 列不接受 1/0 整型字面量，需输出 TRUE/FALSE
            if (dbType == DatabaseType.POSTGRESQL) {
                return ((Boolean) value) ? "TRUE" : "FALSE";
            }
            return ((Boolean) value) ? "1" : "0";
        }
        // @AI-End PgBs2 20260721 Claude
        SimpleDateFormat dtf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        SimpleDateFormat df  = new SimpleDateFormat("yyyy-MM-dd");
        String dateStr = null; String fmt = null;
        if (value instanceof java.sql.Timestamp) { dateStr = dtf.format(value); fmt = "YYYY-MM-DD HH24:MI:SS"; }
        else if (value instanceof java.sql.Date)  { dateStr = df.format(value);  fmt = "YYYY-MM-DD"; }
        else if (value instanceof java.util.Date) { dateStr = dtf.format(value); fmt = "YYYY-MM-DD HH24:MI:SS"; }
        if (dateStr != null) {
            if (dbType == DatabaseType.ORACLE || dbType == DatabaseType.DM)
                return "TO_DATE('" + dateStr + "', '" + fmt + "')";
            return "'" + dateStr + "'";
        }
        String s = value.toString().replace("'", "''");
        return "'" + s + "'";
    }

    private String quoteId(DatabaseType dbType, String id) {
        if (id == null) return "";
        return id.replace("\"", "").replace("'", "").replace("`", "");
    }
    // @AI-End ET017 20260626 Claude

    private String stripTrailingSemicolon(String sql) {
        if (sql == null) {
            return "";
        }
        String s = sql.trim();
        return s.endsWith(";") ? s.substring(0, s.length() - 1).trim() : s;
    }
}
// @AI-End Et4Ex 20260625 Claude
