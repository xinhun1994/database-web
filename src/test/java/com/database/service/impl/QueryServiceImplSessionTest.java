package com.database.service.impl;

import com.database.enums.DatabaseType;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.repository.SlowQueryLogRepository;
import com.database.service.MaskingService;
import com.database.service.QueryHistoryService;
import com.database.service.SqlGuardService;
import com.database.service.SystemSettingsService;
import com.database.util.ConnectionManager;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.sql.Connection;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// @AI-Begin Q4qS2 20261016 Claude Code
/**
 * QueryServiceImpl 页签会话路由单测：携带 sessionId 时事务操作作用于会话级物理连接
 * （同连接不同页签事务互不干扰），且会话级 autoCommit 不持久化到连接配置；
 * 不带 sessionId 时保持共享缓存连接与持久化的旧行为。
 */
class QueryServiceImplSessionTest {

    private static QueryServiceImpl newService(ConnectionConfigRepository repo, ConnectionManager cm) {
        return new QueryServiceImpl(repo, cm,
                mock(QueryHistoryService.class), mock(SqlGuardService.class),
                mock(MaskingService.class), mock(SlowQueryLogRepository.class),
                mock(SystemSettingsService.class));
    }

    private static ConnectionConfig mockPgConfig() {
        ConnectionConfig config = mock(ConnectionConfig.class);
        when(config.getDatabaseType()).thenReturn("postgresql");
        return config;
    }

    @Test
    void setAutoCommit_withSession_appliesToSessionConnectionAndSkipsPersist() throws Exception {
        ConnectionConfigRepository repo = mock(ConnectionConfigRepository.class);
        ConnectionConfig config = mockPgConfig();
        when(repo.findById(7L)).thenReturn(Optional.of(config));
        ConnectionManager cm = mock(ConnectionManager.class);
        Connection sessionConn = mock(Connection.class);
        when(cm.getSessionConnection(eq(7L), eq("qs-1"), any(), eq(DatabaseType.POSTGRESQL)))
                .thenReturn(sessionConn);

        newService(repo, cm).setAutoCommit(7L, false, "qs-1");

        verify(sessionConn).setAutoCommit(false);
        // 会话级提交模式属于页签私有状态，不得写回连接配置（否则会串到其他页签）
        verify(repo, never()).save(any());
        verify(cm, never()).getConnection(anyLong(), any(), any());
    }

    @Test
    void setAutoCommit_withoutSession_usesSharedConnectionAndPersists() throws Exception {
        ConnectionConfigRepository repo = mock(ConnectionConfigRepository.class);
        ConnectionConfig config = mockPgConfig();
        when(repo.findById(7L)).thenReturn(Optional.of(config));
        ConnectionManager cm = mock(ConnectionManager.class);
        Connection sharedConn = mock(Connection.class);
        when(cm.getConnection(eq(7L), any(), eq(DatabaseType.POSTGRESQL))).thenReturn(sharedConn);

        newService(repo, cm).setAutoCommit(7L, true, null);

        verify(sharedConn).setAutoCommit(true);
        verify(config).setAutoCommit(true);
        verify(repo).save(config);
        verify(cm, never()).getSessionConnection(anyLong(), anyString(), any(), any());
    }

    @Test
    void commit_withSession_targetsSessionConnection() throws Exception {
        ConnectionConfigRepository repo = mock(ConnectionConfigRepository.class);
        ConnectionConfig config = mockPgConfig();
        when(repo.findById(7L)).thenReturn(Optional.of(config));
        ConnectionManager cm = mock(ConnectionManager.class);
        Connection sessionConn = mock(Connection.class);
        when(cm.getSessionConnection(eq(7L), eq("qs-1"), any(), eq(DatabaseType.POSTGRESQL)))
                .thenReturn(sessionConn);

        newService(repo, cm).commit(7L, "qs-1");

        verify(sessionConn).commit();
        verify(cm, never()).getConnection(anyLong(), any(), any());
    }

    @Test
    void rollback_withSession_targetsSessionConnection() throws Exception {
        ConnectionConfigRepository repo = mock(ConnectionConfigRepository.class);
        ConnectionConfig config = mockPgConfig();
        when(repo.findById(7L)).thenReturn(Optional.of(config));
        ConnectionManager cm = mock(ConnectionManager.class);
        Connection sessionConn = mock(Connection.class);
        when(cm.getSessionConnection(eq(7L), eq("qs-1"), any(), eq(DatabaseType.POSTGRESQL)))
                .thenReturn(sessionConn);

        newService(repo, cm).rollback(7L, "qs-1");

        verify(sessionConn).rollback();
        verify(cm, never()).getConnection(anyLong(), any(), any());
    }

    @Test
    void getQueryConnection_withSession_routesToSessionCache() throws Exception {
        ConnectionManager cm = mock(ConnectionManager.class);
        Connection sessionConn = mock(Connection.class);
        when(cm.getSessionConnection(eq(7L), eq("qs-9"), any(), eq(DatabaseType.POSTGRESQL)))
                .thenReturn(sessionConn);
        QueryServiceImpl service = newService(mock(ConnectionConfigRepository.class), cm);

        Method m = QueryServiceImpl.class.getDeclaredMethod(
                "getQueryConnection", Long.class, String.class, ConnectionConfig.class, DatabaseType.class);
        m.setAccessible(true);
        Connection result = (Connection) m.invoke(service, 7L, "qs-9", mockPgConfig(), DatabaseType.POSTGRESQL);

        assertSame(sessionConn, result);
        verify(cm, never()).getConnection(anyLong(), any(), any());
    }

    @Test
    void getQueryConnection_blankSession_fallsBackToSharedCache() throws Exception {
        ConnectionManager cm = mock(ConnectionManager.class);
        Connection sharedConn = mock(Connection.class);
        when(cm.getConnection(eq(7L), any(), eq(DatabaseType.POSTGRESQL))).thenReturn(sharedConn);
        QueryServiceImpl service = newService(mock(ConnectionConfigRepository.class), cm);

        Method m = QueryServiceImpl.class.getDeclaredMethod(
                "getQueryConnection", Long.class, String.class, ConnectionConfig.class, DatabaseType.class);
        m.setAccessible(true);
        Connection result = (Connection) m.invoke(service, 7L, "  ", mockPgConfig(), DatabaseType.POSTGRESQL);

        assertSame(sharedConn, result);
        verify(cm, never()).getSessionConnection(anyLong(), anyString(), any(), any());
    }
}
// @AI-End Q4qS2 20261016 Claude Code
