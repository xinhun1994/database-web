package com.database.service.impl;

import com.database.dto.ConnectionDTO;
import com.database.dto.GuardResult;
import com.database.enums.DatabaseType;
import com.database.enums.WriteProtection;
import com.database.model.ConnectionConfig;
import com.database.service.ConnectionService;
import com.database.service.SqlGuardService;
import com.database.service.SystemSettingsService;
import com.database.util.ConnectionManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// @AI-Begin Sg4Im 20260625 Claude
/**
 * {@link SqlGuardService} 实现：静态规则命中 + 影响行数前置预估。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SqlGuardServiceImpl implements SqlGuardService {

    private static final String KEY_DANGEROUS_ROWS_THRESHOLD = "dangerous_rows_threshold";
    private static final long DEFAULT_DANGEROUS_ROWS_THRESHOLD = 10000L;

    /** 从 UPDATE 语句提取表名：UPDATE <table> SET ... */
    private static final Pattern UPDATE_TABLE = Pattern.compile(
            "^UPDATE\\s+([^\\s]+)\\s+SET\\s", Pattern.CASE_INSENSITIVE);
    /** 从 DELETE 语句提取表名：DELETE FROM <table> ... */
    private static final Pattern DELETE_TABLE = Pattern.compile(
            "^DELETE\\s+FROM\\s+([^\\s]+)", Pattern.CASE_INSENSITIVE);

    private final SystemSettingsService systemSettingsService;
    private final ConnectionManager connectionManager;
    private final ConnectionService connectionService;

    @Override
    public GuardResult inspect(String sql, ConnectionConfig conn) {
        // @AI-Begin Sg1Hd 20261015 Claude Code
        // 先剥除注释，防止 “-- 注释\nDROP” 或块注释前缀绕过规则；PL/SQL 块不做多语句判定
        String stripped = stripComments(sql == null ? "" : sql);
        String normalized = normalize(stripped);
        boolean plSqlBlock = normalized.startsWith("BEGIN") || normalized.startsWith("DECLARE");
        if (!plSqlBlock && hasMultipleStatements(stripped)) {
            // 多条语句无法逐条预估，一律拦截（执行入口应先拆分再逐条预检）
            return new GuardResult(true, false, List.of("MULTI_STATEMENT"), null);
        }
        // @AI-End Sg1Hd 20261015 Claude Code
        List<String> hits = new ArrayList<>();

        // @AI-Begin T7sQ2 20260715 Claude
        // 支持 WITH ... SELECT ... 的 CTE 查询语句
        boolean isSelect = normalized.startsWith("SELECT") || normalized.startsWith("WITH");
        // @AI-End T7sQ2 20260715 Claude
        if (normalized.startsWith("DROP")) {
            hits.add("DROP");
        }
        if (normalized.startsWith("TRUNCATE")) {
            hits.add("TRUNCATE");
        }
        boolean isUpdateDelete = normalized.startsWith("UPDATE") || normalized.startsWith("DELETE");
        if (isUpdateDelete && !normalized.contains(" WHERE ")) {
            hits.add("NO_WHERE");
        }

        // READ_ONLY：禁止任何非 SELECT 写操作，直接拦截
        if (WriteProtection.READ_ONLY.name().equals(conn.getWriteProtection()) && !isSelect) {
            return new GuardResult(true, false, List.of("READ_ONLY"), null);
        }

        Long est = isUpdateDelete ? estimateRows(normalized, conn) : null;
        long threshold = systemSettingsService.getLong(
                KEY_DANGEROUS_ROWS_THRESHOLD, DEFAULT_DANGEROUS_ROWS_THRESHOLD);
        if (est != null && est > threshold) {
            hits.add("OVER_THRESHOLD");
        }

        boolean confirm = !hits.isEmpty()
                || WriteProtection.CONFIRM.name().equals(conn.getWriteProtection());
        return new GuardResult(false, confirm, hits, est);
    }

    /**
     * 去注释依赖上游，这里仅做去尾分号 + 空白折叠 + 转大写，便于规则匹配。
     */
    private String normalize(String sql) {
        if (sql == null) {
            return "";
        }
        String s = sql.trim();
        if (s.endsWith(";")) {
            s = s.substring(0, s.length() - 1).trim();
        }
        return s.replaceAll("\\s+", " ").toUpperCase();
    }

    // @AI-Begin Sg2Hd 20261015 Claude Code
    /** 注释感知地剥除 -- 行注释与块注释，保留字符串字面量内容 */
    private String stripComments(String sql) {
        StringBuilder out = new StringBuilder(sql.length());
        int n = sql.length();
        Character quote = null;
        for (int i = 0; i < n; i++) {
            char c = sql.charAt(i);
            char next = i + 1 < n ? sql.charAt(i + 1) : '\0';
            if (quote != null) {
                out.append(c);
                if (c == quote && next == quote) {
                    out.append(next);
                    i++;
                } else if (c == quote) {
                    quote = null;
                }
                continue;
            }
            if (c == '\'' || c == '"') {
                quote = c;
                out.append(c);
            } else if (c == '-' && next == '-') {
                while (i < n && sql.charAt(i) != '\n') {
                    i++;
                }
                out.append(' ');
            } else if (c == '/' && next == '*') {
                i += 2;
                while (i < n && !(sql.charAt(i) == '*' && i + 1 < n && sql.charAt(i + 1) == '/')) {
                    i++;
                }
                i++;
                out.append(' ');
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** 注释剥除后，引号外是否存在两条及以上非空语句（尾部分号允许） */
    private boolean hasMultipleStatements(String stripped) {
        int n = stripped.length();
        Character quote = null;
        for (int i = 0; i < n; i++) {
            char c = stripped.charAt(i);
            if (quote != null) {
                if (c == quote) {
                    quote = null;
                }
                continue;
            }
            if (c == '\'' || c == '"') {
                quote = c;
            } else if (c == ';') {
                for (int j = i + 1; j < n; j++) {
                    if (!Character.isWhitespace(stripped.charAt(j))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
    // @AI-End Sg2Hd 20261015 Claude Code

    /**
     * 将 UPDATE/DELETE 改写为 SELECT COUNT(*) 预估影响行数，失败时返回 null（降级为不可估算）。
     */
    private Long estimateRows(String normalizedSql, ConnectionConfig conn) {
        try {
            String countSql = buildCountSql(normalizedSql);
            if (countSql == null) {
                return null;
            }
            DatabaseType dbType = DatabaseType.fromCode(conn.getDatabaseType());
            ConnectionDTO dto = connectionService.convertEntityToDto(conn);
            Connection connection = connectionManager.getConnection(conn.getId(), dto, dbType);
            try (Statement stmt = connectionManager.createStatementWithTimeout(connection, dbType);
                 ResultSet rs = stmt.executeQuery(countSql)) {
                if (rs.next()) {
                    return rs.getLong(1);
                }
            }
            return null;
        } catch (Exception e) {
            log.warn("预估影响行数失败，降级为不可估算: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 由 UPDATE/DELETE 语句构造 COUNT 语句，仅保留 WHERE 子句。
     */
    private String buildCountSql(String normalizedSql) {
        String table = null;
        Matcher um = UPDATE_TABLE.matcher(normalizedSql);
        Matcher dm = DELETE_TABLE.matcher(normalizedSql);
        if (um.find()) {
            table = um.group(1);
        } else if (dm.find()) {
            table = dm.group(1);
        }
        if (table == null) {
            return null;
        }
        int whereIdx = normalizedSql.indexOf(" WHERE ");
        String where = whereIdx >= 0 ? normalizedSql.substring(whereIdx) : "";
        return "SELECT COUNT(*) FROM " + table + where;
    }
}
// @AI-End Sg4Im 20260625 Claude
