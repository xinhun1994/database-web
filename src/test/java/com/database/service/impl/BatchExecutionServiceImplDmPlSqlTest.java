package com.database.service.impl;

import com.database.enums.DatabaseType;
import com.database.model.ConnectionConfig;
import com.database.repository.BatchExecutionRecordRepository;
import com.database.repository.ConnectionConfigRepository;
import com.database.util.ConnectionManager;
import com.database.util.SqlScriptParser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.Statement;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// @AI-Begin B4xR9 20261215 Claude Code
/**
 * BatchExecutionServiceImpl#executeScriptItemSingle 达梦/Oracle 块级语句处理单测：
 * 达梦 PL/SQL 块应走 executeUpdate 执行并保留 END; 分号；Oracle 行为不变；普通 SQL 分支不受影响。
 * 私有方法/内部类通过反射调用，全部使用 Mockito 假连接，不依赖真实数据库。
 */
class BatchExecutionServiceImplDmPlSqlTest {

    /** 用给定 SQL 构造脚本项并执行 executeScriptItemSingle，返回所用的 Statement mock */
    private static Statement runScriptItem(DatabaseType dbType, String sql, boolean isBlock) throws Exception {
        Connection conn = mock(Connection.class);
        Statement stmt = mock(Statement.class);
        when(conn.createStatement()).thenReturn(stmt);

        ConnectionConfig config = mock(ConnectionConfig.class);
        when(config.getDynamicParams()).thenReturn(null);

        BatchExecutionServiceImpl service = new BatchExecutionServiceImpl(
                mock(ConnectionConfigRepository.class), mock(ConnectionManager.class),
                mock(SqlScriptParser.class), mock(BatchExecutionRecordRepository.class));

        Class<?> itemClass = Class.forName("com.database.service.impl.BatchExecutionServiceImpl$ScriptExecutionItem");
        Constructor<?> itemCtor = itemClass.getDeclaredConstructor();
        itemCtor.setAccessible(true);
        Object item = itemCtor.newInstance();
        invokeSetter(itemClass, item, "setConnectionId", Long.class, 1L);
        invokeSetter(itemClass, item, "setSql", String.class, sql);
        invokeSetter(itemClass, item, "setIsBlockStatement", Boolean.class, isBlock);

        Class<?> taskClass = Class.forName("com.database.service.impl.BatchExecutionServiceImpl$ExecutionTask");
        Constructor<?> taskCtor = taskClass.getDeclaredConstructor(
                String.class, java.util.List.class, java.util.List.class);
        taskCtor.setAccessible(true);
        Object task = taskCtor.newInstance("task-1",
                Collections.singletonList(item), Collections.singletonList(1L));

        Method method = BatchExecutionServiceImpl.class.getDeclaredMethod("executeScriptItemSingle",
                taskClass, Connection.class, itemClass, DatabaseType.class, ConnectionConfig.class);
        method.setAccessible(true);
        method.invoke(service, task, conn, item, dbType, config);
        return stmt;
    }

    private static void invokeSetter(Class<?> clazz, Object target, String name, Class<?> type, Object value)
            throws Exception {
        Method setter = clazz.getDeclaredMethod(name, type);
        setter.setAccessible(true);
        setter.invoke(target, value);
    }

    @Test
    @DisplayName("达梦块级语句：走 executeUpdate 并保留 END; 分号")
    void executeScriptItemSingle_dmBlock_keepsEndSemicolonAndUsesExecuteUpdate() throws Exception {
        String sql = "declare\n  v number;\nbegin\n  v := 1;\nend;";

        Statement stmt = runScriptItem(DatabaseType.DM, sql, true);

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(stmt).executeUpdate(captor.capture());
        assertEquals(sql, captor.getValue());
        assertTrue(captor.getValue().toUpperCase().endsWith("END;"), "达梦块级语句不得误删 END; 分号");
        verify(stmt, never()).execute(anyString());
    }

    @Test
    @DisplayName("Oracle 块级语句：行为保持不变")
    void executeScriptItemSingle_oracleBlock_keepsEndSemicolonAndUsesExecuteUpdate() throws Exception {
        String sql = "declare\n  v number;\nbegin\n  v := 1;\nend;";

        Statement stmt = runScriptItem(DatabaseType.ORACLE, sql, true);

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(stmt).executeUpdate(captor.capture());
        assertEquals(sql, captor.getValue());
        assertTrue(captor.getValue().toUpperCase().endsWith("END;"));
        verify(stmt, never()).execute(anyString());
    }

    @Test
    @DisplayName("达梦块级语句 END 缺少分号时自动补全")
    void executeScriptItemSingle_dmBlockWithoutEndSemicolon_appendsSemicolon() throws Exception {
        String sql = "begin\n  null;\nend";

        Statement stmt = runScriptItem(DatabaseType.DM, sql, true);

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(stmt).executeUpdate(captor.capture());
        assertEquals(sql + ";", captor.getValue());
        verify(stmt, never()).execute(anyString());
    }

    @Test
    @DisplayName("普通 SQL 回归：非块级语句仍走 execute 并剥离末尾分号")
    void executeScriptItemSingle_plainSql_usesExecuteAndStripsSemicolon() throws Exception {
        String sql = "update emp set name = 'x';";

        Statement stmt = runScriptItem(DatabaseType.DM, sql, false);

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(stmt).execute(captor.capture());
        assertEquals("update emp set name = 'x'", captor.getValue());
        verify(stmt, never()).executeUpdate(anyString());
    }
}
// @AI-End B4xR9 20261215 Claude Code
