package com.database.util;

import com.database.enums.DatabaseType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// @AI-Begin R7mK2 20261204 Claude Code
/**
 * ROWID 注入工具（纯静态，便于单测）。
 *
 * <p>ROWID 是 Oracle / 达梦 的伪列，只有单表简单 SELECT 才能安全注入；
 * 多表、子查询、聚合、集合运算等场景一律返回 null，由调用方保持原 SQL 不动。
 */
public final class RowidSqlSupport {
    /** 结果集中 ROWID 注入后使用的列别名（DM 不允许把 rowid 直接用作别名，故用带下划线的内部名） */
    public static final String ROWID_ALIAS = "__ROWID__";
    /** 对外暴露/前端识别用的列名 */
    public static final String ROWID_COLUMN = "ROWID";

    /** FROM 子句在括号深度 0 处的结束关键字 */
    private static final List<String> CLAUSE_TERMINATORS = Arrays.asList(
            "WHERE", "GROUP", "HAVING", "ORDER", "CONNECT", "START",
            "LIMIT", "FETCH", "UNION", "MINUS", "INTERSECT");

    private RowidSqlSupport() {
    }

    /** 仅 ORACLE / DM 支持 ROWID 伪列 */
    public static boolean supportsRowid(DatabaseType dbType) {
        return dbType == DatabaseType.ORACLE || dbType == DatabaseType.DM;
    }

    /**
     * 兼容旧入口：对可安全注入的单表简单 SELECT 返回注入后的 SQL，否则返回 null；
     * 等价于 {@code plan(sql) == null ? null : plan(sql).getSql()}。
     */
    public static String injectRowid(String sql) {
        // @AI-Begin Xa1Pl 20261209 Claude Code
        InjectionPlan injectionPlan = plan(sql);
        return injectionPlan == null ? null : injectionPlan.getSql();
        // @AI-End Xa1Pl 20261209 Claude Code
    }

    // @AI-Begin Zc3Rn 20261209 Claude Code
    /** 注入计划：注入后的 SQL + 解析出的单表引用（schema 可能为 null） */
    public static final class InjectionPlan {
        private final String sql;
        private final String schema;
        private final String table;

        private InjectionPlan(String sql, String schema, String table) {
            this.sql = sql;
            this.schema = schema;
            this.table = table;
        }

        public String getSql() {
            return sql;
        }

        public String getSchema() {
            return schema;
        }

        public String getTable() {
            return table;
        }
    }
    // @AI-End Zc3Rn 20261209 Claude Code

    // @AI-Begin Yb2Qm 20261209 Claude Code
    /**
     * 解析并生成注入计划：返回注入后的 SQL 与解析出的单表引用（schema 可能为 null）；
     * 不可安全注入时返回 null。判定规则与 {@link #injectRowid(String)} 完全一致，且不访问数据库。
     */
    public static InjectionPlan plan(String sql) {
        if (sql == null) {
            return null;
        }
        String trimmed = sql.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        List<Token> tokens = tokenize(trimmed);
        if (tokens.isEmpty()) {
            return null;
        }
        Token selectToken = tokens.get(0);
        if (selectToken.kind != Kind.IDENT || !"SELECT".equals(selectToken.upper)) {
            return null;
        }

        int depth = 0;
        int fromIndex = -1;
        boolean seenFrom = false;
        for (int i = 1; i < tokens.size(); i++) {
            Token token = tokens.get(i);
            if (token.kind == Kind.PUNCT) {
                depth = adjustDepth(token, depth);
                if (depth < 0 || ";".equals(token.text)) {
                    return null;
                }
                continue;
            }
            if (depth != 0 || token.kind != Kind.IDENT) {
                continue;
            }
            String keyword = token.upper;
            if ("FROM".equals(keyword)) {
                if (fromIndex < 0) {
                    fromIndex = i;
                    seenFrom = true;
                }
                continue;
            }
            // select 列表已自带 ROWID 时不重复注入（WHERE 中的 ROWID 不受影响）
            if (!seenFrom && ROWID_COLUMN.equals(keyword)) {
                return null;
            }
            if (isForbiddenKeyword(keyword, i)) {
                return null;
            }
        }
        if (fromIndex < 0) {
            return null;
        }

        List<Token> fromClause = collectFromClause(tokens, fromIndex);
        FromObject fromObject = parseFromQualifier(fromClause);
        if (fromObject == null) {
            return null;
        }

        Token fromToken = tokens.get(fromIndex);
        String selectList = trimmed.substring(selectToken.end, fromToken.start).trim();
        if (selectList.isEmpty()) {
            return null;
        }
        // 裸 * 不能与 ROWID 并列，改写为表名/别名限定符 .*
        String newSelectList = "*".equals(selectList) ? fromObject.qualifier + ".*" : selectList;
        String injected = trimmed.substring(0, selectToken.end)
                + " ROWID AS \"" + ROWID_ALIAS + "\", "
                + newSelectList
                + " "
                + trimmed.substring(fromToken.start);
        return new InjectionPlan(injected, fromObject.schema, fromObject.table);
    }
    // @AI-End Yb2Qm 20261209 Claude Code

    /** 把结果行里的 ROWID_ALIAS 键原位改名为 ROWID（保持其余键不动；无该键则原样返回） */
    public static void normalizeRowidKeys(List<Map<String, Object>> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        for (Map<String, Object> row : records) {
            if (row == null || !row.containsKey(ROWID_ALIAS)) {
                continue;
            }
            Map<String, Object> normalized = new LinkedHashMap<>(row.size());
            for (Map.Entry<String, Object> entry : row.entrySet()) {
                String key = ROWID_ALIAS.equals(entry.getKey()) ? ROWID_COLUMN : entry.getKey();
                normalized.put(key, entry.getValue());
            }
            row.clear();
            row.putAll(normalized);
        }
    }

    private static int adjustDepth(Token token, int depth) {
        if ("(".equals(token.text)) {
            return depth + 1;
        }
        if (")".equals(token.text)) {
            return depth - 1;
        }
        return depth;
    }

    private static boolean isForbiddenKeyword(String keyword, int index) {
        switch (keyword) {
            case "DISTINCT":
            case "UNION":
            case "INTERSECT":
            case "MINUS":
            case "GROUP":
            case "HAVING":
            case "JOIN":
            case "CONNECT":
            case "START":
            case "MODEL":
                return true;
            case "ALL":
                // 仅紧随 SELECT 的 ALL 视为 SELECT ALL 修饰符
                return index == 1;
            default:
                return false;
        }
    }

    /**
     * 截取 FROM 子句词元；FROM 子句内出现括号（派生表/子查询/表函数）或深度 0 逗号（多表）时返回 null。
     */
    private static List<Token> collectFromClause(List<Token> tokens, int fromIndex) {
        for (int j = fromIndex + 1; j < tokens.size(); j++) {
            Token token = tokens.get(j);
            if (token.kind == Kind.PUNCT) {
                if ("(".equals(token.text) || ")".equals(token.text) || ",".equals(token.text)) {
                    return null;
                }
                if (";".equals(token.text)) {
                    return new ArrayList<>(tokens.subList(fromIndex + 1, j));
                }
                continue;
            }
            if (token.kind == Kind.IDENT && CLAUSE_TERMINATORS.contains(token.upper)) {
                return new ArrayList<>(tokens.subList(fromIndex + 1, j));
            }
        }
        return new ArrayList<>(tokens.subList(fromIndex + 1, tokens.size()));
    }

    // @AI-Begin Be5Tp 20261209 Claude Code
    /** FROM 子句解析结果：qualifier 用于 *. 改写，schema/table 用于元数据判定（均已去双引号） */
    private static final class FromObject {
        private final String qualifier;
        private final String schema;
        private final String table;

        private FromObject(String qualifier, String schema, String table) {
            this.qualifier = qualifier;
            this.schema = schema;
            this.table = table;
        }
    }
    // @AI-End Be5Tp 20261209 Claude Code

    /**
     * 解析 FROM 子句：仅接受 表名 / schema.表名 / 表名 别名 / schema.表名 别名 / ... AS 别名。
     * 返回限定符与去引号后的 schema/表名；解析不出唯一表名时返回 null。
     */
    private static FromObject parseFromQualifier(List<Token> clause) {
        if (clause == null || clause.isEmpty()) {
            return null;
        }
        int pos = 0;
        Token name = clause.get(pos);
        if (!isNameToken(name)) {
            return null;
        }
        String lastSegment = name.text;
        // @AI-Begin Cf6Uq 20261209 Claude Code
        String schema = null;
        String table = stripQuotes(name.text);
        // @AI-End Cf6Uq 20261209 Claude Code
        pos++;
        if (pos < clause.size() && isDotToken(clause.get(pos))) {
            pos++;
            if (pos >= clause.size() || !isNameToken(clause.get(pos))) {
                return null;
            }
            // @AI-Begin Dg7Vr 20261209 Claude Code
            schema = table;
            table = stripQuotes(clause.get(pos).text);
            // @AI-End Dg7Vr 20261209 Claude Code
            lastSegment = clause.get(pos).text;
            pos++;
        }
        String alias = null;
        if (pos < clause.size() && isAsKeyword(clause.get(pos))) {
            pos++;
            if (pos >= clause.size() || !isNameToken(clause.get(pos))) {
                return null;
            }
            alias = clause.get(pos).text;
            pos++;
        } else if (pos < clause.size() && isNameToken(clause.get(pos))) {
            alias = clause.get(pos).text;
            pos++;
        }
        if (pos != clause.size()) {
            return null;
        }
        // @AI-Begin Eh8Ws 20261209 Claude Code
        return new FromObject(alias != null ? alias : lastSegment, schema, table);
        // @AI-End Eh8Ws 20261209 Claude Code
    }

    // @AI-Begin Ad4So 20261209 Claude Code
    /** 去掉标识符两侧的双引号（"SCOTT"."EMP" 的每一段 → SCOTT / EMP），非引号标识符原样返回 */
    private static String stripQuotes(String identifier) {
        if (identifier == null || identifier.length() < 2) {
            return identifier;
        }
        if (identifier.charAt(0) == '"' && identifier.charAt(identifier.length() - 1) == '"') {
            return identifier.substring(1, identifier.length() - 1);
        }
        return identifier;
    }
    // @AI-End Ad4So 20261209 Claude Code

    private static boolean isNameToken(Token token) {
        return token.kind == Kind.IDENT || token.kind == Kind.QUOTED_IDENT;
    }

    private static boolean isDotToken(Token token) {
        return token.kind == Kind.PUNCT && ".".equals(token.text);
    }

    private static boolean isAsKeyword(Token token) {
        return token.kind == Kind.IDENT && "AS".equals(token.upper);
    }

    private static List<Token> tokenize(String sql) {
        List<Token> tokens = new ArrayList<>();
        int length = sql.length();
        int i = 0;
        while (i < length) {
            char c = sql.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            // 行注释与块注释只跳过，不参与关键字判定
            if (c == '-' && i + 1 < length && sql.charAt(i + 1) == '-') {
                i += 2;
                while (i < length && sql.charAt(i) != '\n') {
                    i++;
                }
                continue;
            }
            if (c == '/' && i + 1 < length && sql.charAt(i + 1) == '*') {
                i += 2;
                while (i + 1 < length && !(sql.charAt(i) == '*' && sql.charAt(i + 1) == '/')) {
                    i++;
                }
                i = Math.min(length, i + 2);
                continue;
            }
            if (c == '\'') {
                i = addQuotedToken(tokens, sql, i, '\'', Kind.STRING);
                continue;
            }
            if (c == '"') {
                i = addQuotedToken(tokens, sql, i, '"', Kind.QUOTED_IDENT);
                continue;
            }
            if (isIdentStart(c)) {
                int start = i++;
                while (i < length && isIdentPart(sql.charAt(i))) {
                    i++;
                }
                String text = sql.substring(start, i);
                tokens.add(new Token(text, text.toUpperCase(Locale.ROOT), start, i, Kind.IDENT));
                continue;
            }
            if (Character.isDigit(c)) {
                int start = i++;
                while (i < length && (Character.isDigit(sql.charAt(i)) || sql.charAt(i) == '.')) {
                    i++;
                }
                tokens.add(new Token(sql.substring(start, i), null, start, i, Kind.OTHER));
                continue;
            }
            tokens.add(new Token(String.valueOf(c), null, i, i + 1, Kind.PUNCT));
            i++;
        }
        return tokens;
    }

    /** 读取单引号字符串或双引号标识符（支持双写引号转义），返回结束后的下标 */
    private static int addQuotedToken(List<Token> tokens, String sql, int start, char quote, Kind kind) {
        int length = sql.length();
        int i = start + 1;
        while (i < length) {
            if (sql.charAt(i) == quote) {
                if (i + 1 < length && sql.charAt(i + 1) == quote) {
                    i += 2;
                    continue;
                }
                i++;
                break;
            }
            i++;
        }
        tokens.add(new Token(sql.substring(start, i), null, start, i, kind));
        return i;
    }

    private static boolean isIdentStart(char c) {
        return Character.isLetter(c) || c == '_';
    }

    private static boolean isIdentPart(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '$' || c == '#';
    }

    private enum Kind {
        IDENT, QUOTED_IDENT, STRING, OTHER, PUNCT
    }

    private static final class Token {
        private final String text;
        private final String upper;
        private final int start;
        private final int end;
        private final Kind kind;

        private Token(String text, String upper, int start, int end, Kind kind) {
            this.text = text;
            this.upper = upper;
            this.start = start;
            this.end = end;
            this.kind = kind;
        }
    }
}
// @AI-End R7mK2 20261204 Claude Code
