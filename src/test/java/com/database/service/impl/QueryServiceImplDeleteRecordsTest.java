package com.database.service.impl;

import com.database.dto.DeleteRecordsDTO;
import com.database.enums.DatabaseType;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.repository.SlowQueryLogRepository;
import com.database.service.MaskingService;
import com.database.service.QueryHistoryService;
import com.database.service.SqlGuardService;
import com.database.service.SystemSettingsService;
import com.database.util.ConnectionManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// @AI-Begin K4pV7 20261204 Claude Code
/**
 * QueryServiceImpl#deleteRecords 单测：按 ROWID 逐条删除、会话路由、数据库类型与入参校验。
 * 全部使用 Mockito 假连接，不依赖真实数据库。
 */
class QueryServiceImplDeleteRecordsTest {

    private static QueryServiceImpl newService(ConnectionConfigRepository repo, ConnectionManager cm) {
        return new QueryServiceImpl(repo, cm,
                mock(QueryHistoryService.class), mock(SqlGuardService.class),
                mock(MaskingService.class), mock(SlowQueryLogRepository.class),
                mock(SystemSettingsService.class));
    }

    private static ConnectionConfig mockConfig(String databaseType) {
        ConnectionConfig config = mock(ConnectionConfig.class);
        when(config.getDatabaseType()).thenReturn(databaseType);
        return config;
    }

    private static DeleteRecordsDTO dto(String tableName, String... rowids) {
        DeleteRecordsDTO dto = new DeleteRecordsDTO();
        dto.setConnectionId(1L);
        dto.setTableName(tableName);
        dto.setRowids(Arrays.asList(rowids));
        return dto;
    }

    @Test
    @DisplayName("Oracle 连接按 ROWID 逐条执行 DELETE 并累加影响行数")
    void deleteRecords_oracle_deletesEachRowid() throws Exception {
        ConnectionConfigRepository repo = mock(ConnectionConfigRepository.class);
        ConnectionConfig config = mockConfig("oracle");
        when(repo.findById(1L)).thenReturn(Optional.of(config));

        ConnectionManager cm = mock(ConnectionManager.class);
        Connection conn = mock(Connection.class);
        when(cm.getConnection(eq(1L), any(), eq(DatabaseType.ORACLE))).thenReturn(conn);

        PreparedStatement ps = mock(PreparedStatement.class);
        when(cm.prepareStatementWithTimeout(eq(conn), anyString(), eq(DatabaseType.ORACLE))).thenReturn(ps);
        when(ps.executeUpdate()).thenReturn(1, 1);

        int affected = newService(repo, cm).deleteRecords(dto("emp", "AAAABBBB", "CCCCDDDD"));

        assertEquals(2, affected);
        verify(cm, times(2))
                .prepareStatementWithTimeout(eq(conn), eq("DELETE FROM emp WHERE ROWID = ?"), eq(DatabaseType.ORACLE));
        verify(ps).setString(1, "AAAABBBB");
        verify(ps).setString(1, "CCCCDDDD");
        verify(ps, times(2)).executeUpdate();
        verify(cm, never()).getSessionConnection(anyLong(), anyString(), any(), any());
    }

    @Test
    @DisplayName("携带 sessionId 时走页签会话连接，并入库该页签事务上下文")
    void deleteRecords_withSession_routesToSessionConnection() throws Exception {
        ConnectionConfigRepository repo = mock(ConnectionConfigRepository.class);
        ConnectionConfig config = mockConfig("dm");
        when(repo.findById(1L)).thenReturn(Optional.of(config));

        ConnectionManager cm = mock(ConnectionManager.class);
        Connection sessionConn = mock(Connection.class);
        when(cm.getSessionConnection(eq(1L), eq("qs-1"), any(), eq(DatabaseType.DM))).thenReturn(sessionConn);

        PreparedStatement ps = mock(PreparedStatement.class);
        when(cm.prepareStatementWithTimeout(eq(sessionConn), anyString(), eq(DatabaseType.DM))).thenReturn(ps);
        when(ps.executeUpdate()).thenReturn(1);

        DeleteRecordsDTO dto = dto("emp", "AAAABBBB");
        dto.setSessionId("qs-1");

        assertEquals(1, newService(repo, cm).deleteRecords(dto));

        verify(cm).getSessionConnection(eq(1L), eq("qs-1"), any(), eq(DatabaseType.DM));
        verify(cm, never()).getConnection(anyLong(), any(), any());
    }

    @Test
    @DisplayName("非 Oracle/达梦 连接直接拒绝，不建立连接也不执行 SQL")
    void deleteRecords_nonRowidDatabase_rejectedWithoutSql() {
        ConnectionConfigRepository repo = mock(ConnectionConfigRepository.class);
        ConnectionConfig config = mockConfig("mysql");
        when(repo.findById(1L)).thenReturn(Optional.of(config));

        ConnectionManager cm = mock(ConnectionManager.class);

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> newService(repo, cm).deleteRecords(dto("emp", "AAAABBBB")));

        assertTrue(ex.getMessage().contains("仅 Oracle/达梦 支持按 ROWID 删除记录"));
        verifyNoInteractions(cm);
    }

    @Test
    @DisplayName("空 ROWID 列表直接拒绝，不建立连接也不执行 SQL")
    void deleteRecords_emptyRowids_rejectedWithoutSql() {
        ConnectionConfigRepository repo = mock(ConnectionConfigRepository.class);
        ConnectionConfig config = mockConfig("oracle");
        when(repo.findById(1L)).thenReturn(Optional.of(config));

        ConnectionManager cm = mock(ConnectionManager.class);

        DeleteRecordsDTO dto = new DeleteRecordsDTO();
        dto.setConnectionId(1L);
        dto.setTableName("emp");
        dto.setRowids(Collections.emptyList());

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> newService(repo, cm).deleteRecords(dto));

        assertTrue(ex.getMessage().contains("未提供待删除的 ROWID"));
        verifyNoInteractions(cm);
    }
}
// @AI-End K4pV7 20261204 Claude Code
