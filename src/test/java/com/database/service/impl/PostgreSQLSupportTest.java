package com.database.service.impl;

import com.database.enums.DatabaseType;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// @AI-Begin PgTs0 20260721 Claude
/**
 * PostgreSQL 支持相关纯逻辑单测：DDL 生成、dollar-quote 切分、布尔值导出格式。
 * 通过反射调用私有纯方法，构造服务时注入 null 依赖（被测方法不使用这些依赖），无需 Spring 容器与真实数据库。
 */
class PostgreSQLSupportTest {

    /** 反射调用私有方法的小工具 */
    private static Object invoke(Object target, String methodName, Class<?>[] paramTypes, Object... args) throws Exception {
        Method m = target.getClass().getDeclaredMethod(methodName, paramTypes);
        m.setAccessible(true);
        return m.invoke(target, args);
    }

    @Test
    void quoteIdentifier_postgresql_usesDoubleQuotes() throws Exception {
        DatabaseObjectServiceImpl service = new DatabaseObjectServiceImpl(null, null);
        Object result = invoke(service, "quoteIdentifier",
                new Class<?>[]{DatabaseType.class, String.class}, DatabaseType.POSTGRESQL, "MyCol");
        assertEquals("\"MyCol\"", result);
    }

    @Test
    void generateRenameTableSql_postgresql_reusesGaussSyntax() throws Exception {
        DatabaseObjectServiceImpl service = new DatabaseObjectServiceImpl(null, null);
        Object result = invoke(service, "generateRenameTableSql",
                new Class<?>[]{DatabaseType.class, String.class, String.class, String.class},
                DatabaseType.POSTGRESQL, "public", "old_t", "new_t");
        assertEquals("ALTER TABLE \"public\".\"old_t\" RENAME TO \"new_t\"", result);
    }

    @Test
    void generateDropPrimaryKeySql_postgresql_dropsConstraintPkey() throws Exception {
        DatabaseObjectServiceImpl service = new DatabaseObjectServiceImpl(null, null);
        Object result = invoke(service, "generateDropPrimaryKeySql",
                new Class<?>[]{DatabaseType.class, String.class, String.class},
                DatabaseType.POSTGRESQL, "public", "users");
        assertEquals("ALTER TABLE \"public\".\"users\" DROP CONSTRAINT users_pkey", result);
    }

    @Test
    void generateDropColumnSql_postgresql_alterTableDropColumn() throws Exception {
        DatabaseObjectServiceImpl service = new DatabaseObjectServiceImpl(null, null);
        Object result = invoke(service, "generateDropColumnSql",
                new Class<?>[]{DatabaseType.class, String.class, String.class, String.class},
                DatabaseType.POSTGRESQL, "public", "users", "email");
        assertEquals("ALTER TABLE \"public\".\"users\" DROP COLUMN \"email\"", result);
    }

    @Test
    void fastSplitStatements_dollarQuoteKeepsFunctionBodyIntact() throws Exception {
        BatchExecutionServiceImpl service = new BatchExecutionServiceImpl(null, null, null, null);
        List<String> statements = new ArrayList<>();
        String script = "CREATE FUNCTION f() RETURNS void AS $$ BEGIN INSERT INTO t VALUES(1); INSERT INTO t VALUES(2); END $$;\nSELECT 1;";
        invoke(service, "fastSplitStatements",
                new Class<?>[]{String.class, BiConsumer.class},
                script, (BiConsumer<Integer, String>) (idx, sql) -> statements.add(sql));
        // $$ 内部的两个分号不应被切分：期望仅 2 条语句
        assertEquals(2, statements.size(), "dollar-quote 内部的分号不应切分语句");
        assertTrue(statements.get(0).startsWith("CREATE FUNCTION"), "首条应为函数定义");
        assertEquals("SELECT 1", statements.get(1));
    }

    @Test
    void fastSplitStatements_taggedDollarQuoteKeepsBodyIntact() throws Exception {
        BatchExecutionServiceImpl service = new BatchExecutionServiceImpl(null, null, null, null);
        List<String> statements = new ArrayList<>();
        String script = "CREATE FUNCTION f() RETURNS void AS $body$ BEGIN PERFORM 1; PERFORM 2; END $body$; SELECT 2;";
        invoke(service, "fastSplitStatements",
                new Class<?>[]{String.class, BiConsumer.class},
                script, (BiConsumer<Integer, String>) (idx, sql) -> statements.add(sql));
        assertEquals(2, statements.size(), "$tag$ 内部的分号不应切分语句");
    }

    @Test
    void fmtVal_postgresqlBooleanReturnsTrueFalse() throws Exception {
        ExportTaskExecutor executor = new ExportTaskExecutor(null, null, null, null, null, null, null);
        Object t = invoke(executor, "fmtVal",
                new Class<?>[]{Object.class, DatabaseType.class}, Boolean.TRUE, DatabaseType.POSTGRESQL);
        Object f = invoke(executor, "fmtVal",
                new Class<?>[]{Object.class, DatabaseType.class}, Boolean.FALSE, DatabaseType.POSTGRESQL);
        assertEquals("TRUE", t);
        assertEquals("FALSE", f);
    }

    @Test
    void fmtVal_mysqlBooleanKeepsZeroOne() throws Exception {
        ExportTaskExecutor executor = new ExportTaskExecutor(null, null, null, null, null, null, null);
        Object t = invoke(executor, "fmtVal",
                new Class<?>[]{Object.class, DatabaseType.class}, Boolean.TRUE, DatabaseType.MYSQL);
        assertEquals("1", t);
    }
}
// @AI-End PgTs0 20260721 Claude
