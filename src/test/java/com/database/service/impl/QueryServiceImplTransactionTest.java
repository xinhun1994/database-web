package com.database.service.impl;

import com.database.enums.DatabaseType;
import com.database.repository.ConnectionConfigRepository;
import com.database.repository.SlowQueryLogRepository;
import com.database.service.MaskingService;
import com.database.service.QueryHistoryService;
import com.database.service.SqlGuardService;
import com.database.service.SystemSettingsService;
import com.database.util.ConnectionManager;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// @AI-Begin T1qRa 20260804 Claude
/**
 * QueryServiceImpl 事务清理单测：验证 SQL 执行失败且处于手动提交（autoCommit=false）时，
 * 立即回滚事务，避免 PostgreSQL 事务进入 aborted 状态后被缓存连接复用，导致后续查询全部 25P02。
 * 通过反射调用私有 executeSelectQuery，注入 mock 依赖，无需 Spring 容器与真实数据库。
 */
class QueryServiceImplTransactionTest {

    /** 反射调用私有方法的小工具 */
    private static Object invoke(Object target, String name, Class<?>[] types, Object... args) throws Exception {
        Method m = target.getClass().getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m.invoke(target, args);
    }

    @Test
    void executeSelectQuery_countFails_underManualCommit_rollsBackBeforeRethrow() throws Exception {
        ConnectionManager cm = mock(ConnectionManager.class);
        QueryServiceImpl service = new QueryServiceImpl(
                mock(ConnectionConfigRepository.class), cm,
                mock(QueryHistoryService.class), mock(SqlGuardService.class),
                mock(MaskingService.class), mock(SlowQueryLogRepository.class),
                mock(SystemSettingsService.class));

        Connection conn = mock(Connection.class);
        DatabaseMetaData meta = mock(DatabaseMetaData.class);
        when(conn.getMetaData()).thenReturn(meta);
        when(meta.getDriverName()).thenReturn("PostgreSQL JDBC Driver");
        when(conn.isClosed()).thenReturn(false);
        when(conn.getAutoCommit()).thenReturn(false);

        Statement stmt = mock(Statement.class);
        when(cm.createStatementWithTimeout(eq(conn), eq(DatabaseType.POSTGRESQL))).thenReturn(stmt);
        // 模拟 count 语句执行失败（表不存在，PostgreSQL SQLState=42P01）
        when(stmt.executeQuery(anyString())).thenThrow(new SQLException("关系 operation_log 不存在", "42P01"));

        InvocationTargetException ite = assertThrows(InvocationTargetException.class, () ->
                invoke(service, "executeSelectQuery",
                        new Class<?>[]{Connection.class, String.class, Integer.class, Integer.class},
                        conn, "select * from \"patch-manager\".operation_log", 1, 10));
        assertTrue(ite.getCause() instanceof SQLException, "应原样抛出 SQLException");
        // 关键断言：失败后必须回滚，清理 aborted 事务，避免污染后续复用的缓存连接
        verify(conn).rollback();
    }

    @Test
    void executeSelectQuery_countFails_underAutoCommit_doesNotRollback() throws Exception {
        ConnectionManager cm = mock(ConnectionManager.class);
        QueryServiceImpl service = new QueryServiceImpl(
                mock(ConnectionConfigRepository.class), cm,
                mock(QueryHistoryService.class), mock(SqlGuardService.class),
                mock(MaskingService.class), mock(SlowQueryLogRepository.class),
                mock(SystemSettingsService.class));

        Connection conn = mock(Connection.class);
        DatabaseMetaData meta = mock(DatabaseMetaData.class);
        when(conn.getMetaData()).thenReturn(meta);
        when(meta.getDriverName()).thenReturn("PostgreSQL JDBC Driver");
        when(conn.isClosed()).thenReturn(false);
        // 自动提交模式：单条失败由驱动自动回滚，应用层无需也不应再调 rollback
        when(conn.getAutoCommit()).thenReturn(true);

        Statement stmt = mock(Statement.class);
        when(cm.createStatementWithTimeout(eq(conn), eq(DatabaseType.POSTGRESQL))).thenReturn(stmt);
        when(stmt.executeQuery(anyString())).thenThrow(new SQLException("关系 operation_log 不存在", "42P01"));

        assertThrows(InvocationTargetException.class, () ->
                invoke(service, "executeSelectQuery",
                        new Class<?>[]{Connection.class, String.class, Integer.class, Integer.class},
                        conn, "select * from \"patch-manager\".operation_log", 1, 10));
        // 自动提交模式下不应触发 rollback
        verify(conn, org.mockito.Mockito.never()).rollback();
    }
}
// @AI-End T1qRa 20260804 Claude
