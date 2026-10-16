package com.database.service.ai.agent;

// @AI-Begin Ag5gG 20261015 Claude Code

/**
 * Agent 执行 SQL 的本地安全校验（应用层 fail-closed 兜底，M4 会与 SqlGuard 统一加固）。
 * 注释感知：剥除 -- 行注释与块注释、识别单/双引号字符串后再判定，防止注释夹带多语句绕过。
 */
public final class AgentSqlSafety {

    private AgentSqlSafety() {
    }

    /** 去掉 SQL 注释（保留字符串字面量中的注释符号） */
    public static String stripComments(String sql) {
        if (sql == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(sql.length());
        int n = sql.length();
        Character quote = null;
        for (int i = 0; i < n; i++) {
            char c = sql.charAt(i);
            char next = i + 1 < n ? sql.charAt(i + 1) : '\0';
            if (quote != null) {
                out.append(c);
                // SQL 中 '' 与 "" 为转义引号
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

    /**
     * 是否为单条语句：注释剥除后，引号外只允许末尾一个分号。
     * 多条 SQL（含注释夹带）一律拒绝。
     */
    public static boolean isSingleStatement(String sql) {
        String stripped = stripComments(sql);
        int n = stripped.length();
        Character quote = null;
        int semicolons = 0;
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
                semicolons++;
                // 分号后若还有非空白字符即视为第二条语句
                for (int j = i + 1; j < n; j++) {
                    if (!Character.isWhitespace(stripped.charAt(j))) {
                        return false;
                    }
                }
            }
        }
        return semicolons <= 1;
    }

    /** 注释剥除后是否为只读查询（SELECT / WITH 开头） */
    public static boolean isSelectOnly(String sql) {
        String head = stripComments(sql).trim().toLowerCase();
        return head.startsWith("select") || head.startsWith("with");
    }
}
// @AI-End Ag5gG 20261015 Claude Code
