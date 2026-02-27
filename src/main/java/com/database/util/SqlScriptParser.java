package com.database.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * SQL脚本解析器
 * 支持解析多个SQL语句和存储过程
 * 正确处理Oracle PL/SQL块、字符串、注释等
 */
@Component
@Slf4j
public class SqlScriptParser {
    
    /**
     * 解析SQL脚本，提取所有SQL语句
     * @param script SQL脚本内容
     * @return SQL语句列表
     */
    public List<ParsedSqlStatement> parseScript(String script) {
        if (script == null || script.trim().isEmpty()) {
            return new ArrayList<>();
        }
        
        List<ParsedSqlStatement> statements = new ArrayList<>();
        
        // 使用智能解析方法
        List<String> sqlStatements = parseStatements(script);
        
        for (int i = 0; i < sqlStatements.size(); i++) {
            String sql = sqlStatements.get(i).trim();
            if (!sql.isEmpty()) {
                // 判断是否为块级语句（存储过程、函数、PL/SQL块等）
                boolean isBlock = isBlockStatement(sql);
                statements.add(new ParsedSqlStatement(i, sql, isBlock));
            }
        }
        
        return statements;
    }
    
    /**
     * 流式解析SQL脚本，每解析出一条SQL就回调一次，用于边解析边执行的场景
     * @param script SQL脚本内容
     * @param consumer 每解析出一条SQL时调用
     */
    public void forEachStatement(String script, Consumer<ParsedSqlStatement> consumer) {
        if (script == null || script.trim().isEmpty() || consumer == null) {
            return;
        }
        parseStatementsStreaming(script, consumer);
    }
    
    /**
     * 流式解析：每解析出一条SQL就回调，用于边解析边执行
     */
    private void parseStatementsStreaming(String script, Consumer<ParsedSqlStatement> consumer) {
        if (script == null || consumer == null) return;
        processStatements(script, (idx, sql) -> {
            if (!sql.isEmpty()) {
                consumer.accept(new ParsedSqlStatement(idx, sql, isBlockStatement(sql)));
            }
        });
    }
    
    /**
     * 智能解析SQL语句
     * 正确处理：
     * 1. 字符串中的分号
     * 2. 注释
     * 3. PL/SQL块（BEGIN...END）
     * 4. Oracle的 / 分隔符
     * 5. 存储过程、函数等
     */
    private List<String> parseStatements(String script) {
        List<String> statements = new ArrayList<>();
        processStatements(script, (idx, sql) -> statements.add(sql));
        return statements;
    }
    
    /**
     * 核心解析逻辑：遍历脚本，每解析出一条语句调用 onStatement(index, sql)
     */
    private void processStatements(String script, java.util.function.BiConsumer<Integer, String> onStatement) {
        if (script == null || onStatement == null) return;
        final int[] statementIndex = {0};
        
        script = script.replaceAll("\\r\\n", "\n").replaceAll("\\r", "\n");
        
        StringBuilder currentStatement = new StringBuilder();
        int len = script.length();
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;
        boolean inLineComment = false;
        boolean inBlockComment = false;
        int blockDepth = 0; // PL/SQL块嵌套深度
        boolean inPlSqlBlock = false;
        
        for (int i = 0; i < len; i++) {
            char c = script.charAt(i);
            char nextChar = i < len - 1 ? script.charAt(i + 1) : '\0';
            
            // 处理单行注释
            if (!inSingleQuote && !inDoubleQuote && !inBlockComment && !inLineComment && c == '-' && nextChar == '-') {
                inLineComment = true;
                // 不添加注释符号到语句中，直接跳过
                i++; // 跳过第二个 '-'
                continue;
            }
            
            if (inLineComment) {
                // 注释内容不添加到语句中
                if (c == '\n') {
                    inLineComment = false;
                    // 换行符保留，用于保持语句结构
                    currentStatement.append(c);
                }
                // 其他注释内容直接忽略
                continue;
            }
            
            // 处理块注释
            if (!inSingleQuote && !inDoubleQuote && !inBlockComment && !inLineComment && c == '/' && nextChar == '*') {
                inBlockComment = true;
                // 不添加注释符号到语句中，直接跳过
                i++; // 跳过 '*'
                continue;
            }
            
            if (inBlockComment) {
                // 注释内容不添加到语句中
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
                    currentStatement.append(c).append(nextChar);
                    i++; // 跳过下一个字符
                    continue;
                }
                inSingleQuote = !inSingleQuote;
                currentStatement.append(c);
                continue;
            }
            
            // 处理双引号字符串
            if (!inSingleQuote && c == '"') {
                inDoubleQuote = !inDoubleQuote;
                currentStatement.append(c);
                continue;
            }
            
            // 在字符串中，直接添加字符
            if (inSingleQuote || inDoubleQuote) {
                currentStatement.append(c);
                continue;
            }
            
            // 处理PL/SQL块（DECLARE...BEGIN...END）和存储过程/函数等
            // 只在非注释、非字符串状态下检测关键字
            if (!inLineComment && !inBlockComment && !inSingleQuote && !inDoubleQuote) {
                // 检查当前位置是否在单词边界
                boolean isWordBoundary = (i == 0 || !Character.isLetterOrDigit(script.charAt(i - 1)));
                
                if (isWordBoundary) {
                    String remaining = script.substring(i);
                    String upperRemaining = remaining.toUpperCase();
                
                // 检测CREATE OR REPLACE PROCEDURE/FUNCTION/TRIGGER/PACKAGE/TYPE等（存储过程、函数等）
                // 这些是块级语句，必须作为一个整体，不能被拆分
                if ((upperRemaining.startsWith("CREATE OR REPLACE PROCEDURE") && 
                     (remaining.length() == 27 || !Character.isLetterOrDigit(remaining.charAt(27)))) ||
                    (upperRemaining.startsWith("CREATE PROCEDURE") && 
                     (remaining.length() == 16 || !Character.isLetterOrDigit(remaining.charAt(16)))) ||
                    (upperRemaining.startsWith("CREATE OR REPLACE FUNCTION") && 
                     (remaining.length() == 26 || !Character.isLetterOrDigit(remaining.charAt(26)))) ||
                    (upperRemaining.startsWith("CREATE FUNCTION") && 
                     (remaining.length() == 15 || !Character.isLetterOrDigit(remaining.charAt(15)))) ||
                    (upperRemaining.startsWith("CREATE OR REPLACE TRIGGER") && 
                     (remaining.length() == 25 || !Character.isLetterOrDigit(remaining.charAt(25)))) ||
                    (upperRemaining.startsWith("CREATE TRIGGER") && 
                     (remaining.length() == 14 || !Character.isLetterOrDigit(remaining.charAt(14)))) ||
                    (upperRemaining.startsWith("CREATE OR REPLACE PACKAGE") && 
                     (remaining.length() == 25 || !Character.isLetterOrDigit(remaining.charAt(25)))) ||
                    (upperRemaining.startsWith("CREATE PACKAGE") && 
                     (remaining.length() == 14 || !Character.isLetterOrDigit(remaining.charAt(14)))) ||
                    (upperRemaining.startsWith("CREATE OR REPLACE TYPE") && 
                     (remaining.length() == 22 || !Character.isLetterOrDigit(remaining.charAt(22)))) ||
                    (upperRemaining.startsWith("CREATE TYPE") && 
                     (remaining.length() == 11 || !Character.isLetterOrDigit(remaining.charAt(11))))) {
                    if (!inPlSqlBlock) {
                        inPlSqlBlock = true;
                        blockDepth = 0; // 存储过程/函数等从0开始，遇到BEGIN时深度变为1
                    }
                }
                // 检测DECLARE关键字（单词边界）- DECLARE标记PL/SQL块的开始
                else if (upperRemaining.startsWith("DECLARE") && 
                    (remaining.length() == 7 || !Character.isLetterOrDigit(remaining.charAt(7)))) {
                    if (!inPlSqlBlock) {
                        inPlSqlBlock = true;
                        blockDepth = 0; // DECLARE时深度为0，遇到BEGIN时深度变为1
                    }
                }
                // 检测BEGIN关键字（单词边界）
                else if (upperRemaining.startsWith("BEGIN") && 
                    (remaining.length() == 5 || !Character.isLetterOrDigit(remaining.charAt(5)))) {
                    if (!inPlSqlBlock) {
                        inPlSqlBlock = true;
                        blockDepth = 1;
                    } else {
                        blockDepth++;
                    }
                }
                // 检测END关键字
                else if (inPlSqlBlock && upperRemaining.startsWith("END") &&
                         (remaining.length() == 3 || !Character.isLetterOrDigit(remaining.charAt(3)))) {
                    // 检查是否是END IF, END LOOP等嵌套结构
                    if (upperRemaining.startsWith("END IF") || 
                        upperRemaining.startsWith("END LOOP") || 
                        upperRemaining.startsWith("END CASE") || 
                        upperRemaining.startsWith("END WHILE") ||
                        upperRemaining.startsWith("END FOR")) {
                        // 这是嵌套的END，减少深度但不结束PL/SQL块
                        if (blockDepth > 0) {
                            blockDepth--;
                        }
                    } else {
                        // 这是PL/SQL块的END（最外层的END）
                        // 注意：即使blockDepth为0，也不立即结束块，需要等待 / 分隔符
                        if (blockDepth > 0) {
                            blockDepth--;
                        }
                        // blockDepth为0时，表示最外层END，但块还未结束，需要等待 /
                        // 不要设置 inPlSqlBlock = false，等待 / 的到来
                    }
                }
                // 检测嵌套的IF, LOOP等
                else if (inPlSqlBlock && (
                    upperRemaining.startsWith("IF ") ||
                    upperRemaining.startsWith("LOOP ") ||
                    upperRemaining.startsWith("CASE ") ||
                    upperRemaining.startsWith("WHILE ") ||
                    upperRemaining.startsWith("FOR "))) {
                        blockDepth++;
                    }
                }
            }
            
            // 先添加字符到当前语句（注释内容不会到达这里）
            currentStatement.append(c);
            
            // 检查语句结束
            boolean isStatementEnd = false;
            
            // Oracle的 / 分隔符（单独一行，前后可能有空白）
            // 注意：必须在非注释、非字符串状态下检测
            // 对于PL/SQL块，/ 是必需的执行分隔符，表示块结束
            if (!inLineComment && !inBlockComment && !inSingleQuote && !inDoubleQuote &&
                c == '/' && (i == 0 || script.charAt(i - 1) == '\n' || 
                Character.isWhitespace(script.charAt(i - 1)))) {
                // 检查后面是否是换行或文件结束
                int j = i + 1;
                boolean foundNewline = false;
                while (j < len && Character.isWhitespace(script.charAt(j))) {
                    if (script.charAt(j) == '\n') {
                        foundNewline = true;
                        break;
                    }
                    j++;
                }
                // 如果 / 后面是换行或文件结束
                if (foundNewline || j >= len) {
                    // / 总是表示语句结束（无论是PL/SQL块还是普通SQL）
                    isStatementEnd = true;
                }
            }
            
            // 分号结束（但不在PL/SQL块中，也不在注释中）
            // 注意：PL/SQL块中的分号（如END;）不应该结束整个块，只有块外的分号才结束
            if (!inLineComment && !inBlockComment && c == ';' && !inPlSqlBlock) {
                isStatementEnd = true;
            }
            
            // 文件结束
            if (i == len - 1) {
                isStatementEnd = true;
            }
            
            if (isStatementEnd) {
                String statement = currentStatement.toString().trim();
                
                // 判断是否为PL/SQL块
                boolean isPlSqlBlock = isBlockStatement(statement);
                
                // 对于PL/SQL块：只移除末尾的 /，保留END;中的分号（Oracle需要）
                // 对于普通SQL：移除末尾的 / 或 ;
                if (isPlSqlBlock) {
                    // PL/SQL块：只移除末尾的 /，保留分号
                    if (statement.endsWith("/")) {
                        statement = statement.substring(0, statement.length() - 1).trim();
                    }
                    // 保留END;中的分号，不移除
                } else {
                    // 普通SQL语句：移除末尾的 / 或 ;
                    if (statement.endsWith("/")) {
                        statement = statement.substring(0, statement.length() - 1).trim();
                    } else if (statement.endsWith(";")) {
                        statement = statement.substring(0, statement.length() - 1).trim();
                    }
                }
                
                if (!statement.isEmpty()) {
                    onStatement.accept(statementIndex[0]++, statement);
                }
                
                currentStatement.setLength(0);
                inPlSqlBlock = false;
                blockDepth = 0;
            }
        }
        
        // 处理最后一个未完成的语句
        String lastStatement = currentStatement.toString().trim();
        if (!lastStatement.isEmpty()) {
            boolean isPlSqlBlock = isBlockStatement(lastStatement);
            if (isPlSqlBlock) {
                if (lastStatement.endsWith("/")) {
                    lastStatement = lastStatement.substring(0, lastStatement.length() - 1).trim();
                }
            } else {
                if (lastStatement.endsWith("/")) {
                    lastStatement = lastStatement.substring(0, lastStatement.length() - 1).trim();
                } else if (lastStatement.endsWith(";")) {
                    lastStatement = lastStatement.substring(0, lastStatement.length() - 1).trim();
                }
            }
            if (!lastStatement.isEmpty()) {
                onStatement.accept(statementIndex[0]++, lastStatement);
            }
        }
    }
    
    /**
     * 判断是否为块级语句（存储过程、函数、PL/SQL块等）
     */
    private boolean isBlockStatement(String sql) {
        String upperSql = sql.toUpperCase().trim();
        return upperSql.startsWith("CREATE PROCEDURE") ||
               upperSql.startsWith("CREATE OR REPLACE PROCEDURE") ||
               upperSql.startsWith("CREATE FUNCTION") ||
               upperSql.startsWith("CREATE OR REPLACE FUNCTION") ||
               upperSql.startsWith("CREATE TRIGGER") ||
               upperSql.startsWith("CREATE OR REPLACE TRIGGER") ||
               upperSql.startsWith("CREATE PACKAGE") ||
               upperSql.startsWith("CREATE OR REPLACE PACKAGE") ||
               upperSql.startsWith("CREATE TYPE") ||
               upperSql.startsWith("CREATE OR REPLACE TYPE") ||
               upperSql.contains("BEGIN") && upperSql.contains("END") ||
               upperSql.startsWith("DECLARE");
    }
    
    /**
     * 解析后的SQL语句
     */
    public static class ParsedSqlStatement {
        private final int index;
        private final String sql;
        private final boolean isBlockStatement; // 是否为块级语句（存储过程等）
        
        public ParsedSqlStatement(int index, String sql, boolean isBlockStatement) {
            this.index = index;
            this.sql = sql;
            this.isBlockStatement = isBlockStatement;
        }
        
        public int getIndex() {
            return index;
        }
        
        public String getSql() {
            return sql;
        }
        
        public boolean isBlockStatement() {
            return isBlockStatement;
        }
    }
}

