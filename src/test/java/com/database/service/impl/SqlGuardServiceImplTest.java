package com.database.service.impl;

import com.database.dto.ConnectionDTO;
import com.database.dto.GuardResult;
import com.database.model.ConnectionConfig;
import com.database.service.ConnectionService;
import com.database.service.SystemSettingsService;
import com.database.util.ConnectionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

// @AI-Begin Sg9Tt 20260625 Claude
/**
 * {@link SqlGuardServiceImpl} 纯逻辑单测：规则命中、只读拦截、超阈值、确认模式。
 */
class SqlGuardServiceImplTest {

    private SystemSettingsService systemSettingsService;
    private ConnectionManager connectionManager;
    private ConnectionService connectionService;
    private SqlGuardServiceImpl service;

    @BeforeEach
    void setUp() {
        systemSettingsService = mock(SystemSettingsService.class);
        connectionManager = mock(ConnectionManager.class);
        connectionService = mock(ConnectionService.class);
        lenient().when(systemSettingsService.getLong(eq("dangerous_rows_threshold"), anyLong()))
                .thenReturn(10000L);
        service = new SqlGuardServiceImpl(systemSettingsService, connectionManager, connectionService);
    }

    private ConnectionConfig conn(String writeProtection) {
        ConnectionConfig c = new ConnectionConfig();
        c.setId(1L);
        c.setDatabaseType("mysql");
        c.setWriteProtection(writeProtection);
        return c;
    }

    @Test
    void updateWithoutWhereHitsNoWhereAndNeedsConfirm() throws Exception {
        // estimateRows 无法连库时降级为 null
        when(connectionService.convertEntityToDto(any())).thenReturn(new ConnectionDTO());
        when(connectionManager.getConnection(anyLong(), any(), any()))
                .thenThrow(new RuntimeException("no db in unit test"));

        GuardResult r = service.inspect("UPDATE t SET a = 1", conn("NONE"));

        assertFalse(r.isBlocked());
        assertTrue(r.isNeedConfirm());
        assertTrue(r.getHitRules().contains("NO_WHERE"));
        assertNull(r.getEstimatedRows());
    }

    @Test
    void dropIsFlaggedForConfirm() {
        GuardResult r = service.inspect("DROP TABLE t", conn("NONE"));
        assertFalse(r.isBlocked());
        assertTrue(r.isNeedConfirm());
        assertTrue(r.getHitRules().contains("DROP"));
    }

    @Test
    void truncateIsFlaggedForConfirm() {
        GuardResult r = service.inspect("TRUNCATE TABLE t", conn("NONE"));
        assertTrue(r.getHitRules().contains("TRUNCATE"));
        assertTrue(r.isNeedConfirm());
    }

    @Test
    void readOnlyConnectionBlocksWrite() {
        GuardResult r = service.inspect("DELETE FROM t WHERE id = 1", conn("READ_ONLY"));
        assertTrue(r.isBlocked());
        assertTrue(r.getHitRules().contains("READ_ONLY"));
    }

    @Test
    void readOnlyConnectionAllowsSelect() {
        GuardResult r = service.inspect("SELECT * FROM t", conn("READ_ONLY"));
        assertFalse(r.isBlocked());
        assertFalse(r.isNeedConfirm());
        assertTrue(r.getHitRules().isEmpty());
    }

    @Test
    void overThresholdIsFlagged() throws Exception {
        Connection connection = mock(Connection.class);
        Statement stmt = mock(Statement.class);
        ResultSet rs = mock(ResultSet.class);
        when(connectionService.convertEntityToDto(any())).thenReturn(new ConnectionDTO());
        when(connectionManager.getConnection(anyLong(), any(), any())).thenReturn(connection);
        when(connectionManager.createStatementWithTimeout(eq(connection), any())).thenReturn(stmt);
        when(stmt.executeQuery(anyString())).thenReturn(rs);
        when(rs.next()).thenReturn(true);
        when(rs.getLong(1)).thenReturn(50000L);

        GuardResult r = service.inspect("UPDATE t SET a = 1 WHERE b = 2", conn("NONE"));

        assertEquals(50000L, r.getEstimatedRows());
        assertTrue(r.getHitRules().contains("OVER_THRESHOLD"));
        assertTrue(r.isNeedConfirm());
    }

    @Test
    void confirmModeRequiresConfirmEvenWhenNoRuleHit() throws Exception {
        Connection connection = mock(Connection.class);
        Statement stmt = mock(Statement.class);
        ResultSet rs = mock(ResultSet.class);
        when(connectionService.convertEntityToDto(any())).thenReturn(new ConnectionDTO());
        when(connectionManager.getConnection(anyLong(), any(), any())).thenReturn(connection);
        when(connectionManager.createStatementWithTimeout(eq(connection), any())).thenReturn(stmt);
        when(stmt.executeQuery(anyString())).thenReturn(rs);
        when(rs.next()).thenReturn(true);
        when(rs.getLong(1)).thenReturn(5L);

        GuardResult r = service.inspect("UPDATE t SET a = 1 WHERE b = 2", conn("CONFIRM"));

        assertFalse(r.isBlocked());
        assertTrue(r.isNeedConfirm());
        assertTrue(r.getHitRules().isEmpty());
    }

    // @AI-Begin Sg3Hd 20261015 Claude Code
    @Test
    void dropHiddenByLineCommentIsStillFlagged() {
        GuardResult r = service.inspect("-- harmless comment\nDROP TABLE t", conn("NONE"));
        assertTrue(r.getHitRules().contains("DROP"));
    }

    @Test
    void multipleStatementsAreBlocked() {
        GuardResult r = service.inspect(
                "SELECT * FROM t; DELETE FROM t", conn("NONE"));
        assertTrue(r.isBlocked());
        assertTrue(r.getHitRules().contains("MULTI_STATEMENT"));
    }

    @Test
    void trailingSemicolonSingleStatementIsNotMultiStatement() {
        GuardResult r = service.inspect("DROP TABLE t;", conn("NONE"));
        assertFalse(r.isBlocked());
        assertTrue(r.getHitRules().contains("DROP"));
    }

    @Test
    void semicolonInsideStringLiteralIsNotStatementSeparator() {
        GuardResult r = service.inspect(
                "UPDATE t SET name = 'a;b' WHERE id = 1", conn("NONE"));
        assertFalse(r.isBlocked());
    }
    // @AI-End Sg3Hd 20261015 Claude Code
}
// @AI-End Sg9Tt 20260625 Claude
