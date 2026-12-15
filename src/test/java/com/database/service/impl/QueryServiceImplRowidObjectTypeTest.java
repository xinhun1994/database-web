package com.database.service.impl;

import com.database.repository.ConnectionConfigRepository;
import com.database.repository.SlowQueryLogRepository;
import com.database.service.MaskingService;
import com.database.service.QueryHistoryService;
import com.database.service.SqlGuardService;
import com.database.service.SystemSettingsService;
import com.database.util.ConnectionManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
// @AI-Begin Zf2Gh 20261209 Claude Code
import java.sql.SQLFeatureNotSupportedException;
// @AI-End Zf2Gh 20261209 Claude Code

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
// @AI-Begin Yh5Mn 20261209 Claude Code
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
// @AI-End Yh5Mn 20261209 Claude Code
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// @AI-Begin Nq9Fb 20261209 Claude Code
/**
 * QueryServiceImpl ROWID 注入对象类型判定单测：
 * 只有元数据明确为 TABLE / BASE TABLE 的基表才允许注入 ROWID；
 * 视图（含物化视图）、同义词、查不到、元数据异常一律保守判定为不可注入。
 */
class QueryServiceImplRowidObjectTypeTest {

    /** 构造与 QueryServiceImplSessionTest 相同的 7 参依赖 */
    private static QueryServiceImpl newService() {
        return new QueryServiceImpl(
                mock(ConnectionConfigRepository.class), mock(ConnectionManager.class),
                mock(QueryHistoryService.class), mock(SqlGuardService.class),
                mock(MaskingService.class), mock(SlowQueryLogRepository.class),
                mock(SystemSettingsService.class));
    }

    /** 反射调用私有判定方法 isRowidEligibleObject(Connection, String, String) */
    private static boolean invokeEligible(Connection conn, String schema, String table) throws Exception {
        Method method = QueryServiceImpl.class.getDeclaredMethod(
                "isRowidEligibleObject", Connection.class, String.class, String.class);
        method.setAccessible(true);
        return (Boolean) method.invoke(newService(), conn, schema, table);
    }

    /** 连接 mock：当前 schema 固定为 APP，getTables 每次返回同一个 ResultSet mock */
    private static Connection mockConnection(DatabaseMetaData metaData, ResultSet rs) throws SQLException {
        Connection conn = mock(Connection.class);
        when(conn.getMetaData()).thenReturn(metaData);
        when(conn.getSchema()).thenReturn("APP");
        when(metaData.getTables(any(), any(), any(), any())).thenReturn(rs);
        return conn;
    }

    @Test
    @DisplayName("TABLE 类型：判定为可注入基表")
    void tableTypeTable_isEligible() throws Exception {
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        ResultSet rs = mock(ResultSet.class);
        when(rs.next()).thenReturn(true, false);
        when(rs.getString("TABLE_TYPE")).thenReturn("TABLE");

        assertTrue(invokeEligible(mockConnection(metaData, rs), null, "EMP"));
        verify(rs).close();
    }

    @Test
    @DisplayName("VIEW 类型：不注入")
    void tableTypeView_isNotEligible() throws Exception {
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        ResultSet rs = mock(ResultSet.class);
        when(rs.next()).thenReturn(true, false);
        when(rs.getString("TABLE_TYPE")).thenReturn("VIEW");

        assertFalse(invokeEligible(mockConnection(metaData, rs), null, "V_EMP"));
    }

    @Test
    @DisplayName("MATERIALIZED VIEW 类型：不注入")
    void tableTypeMaterializedView_isNotEligible() throws Exception {
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        ResultSet rs = mock(ResultSet.class);
        when(rs.next()).thenReturn(true, false);
        when(rs.getString("TABLE_TYPE")).thenReturn("MATERIALIZED VIEW");

        assertFalse(invokeEligible(mockConnection(metaData, rs), "SCOTT", "MV_EMP"));
    }

    @Test
    @DisplayName("先 SYNONYM 后 TABLE：继续看下一行并判定为可注入")
    void tableTypeSynonymThenTable_isEligible() throws Exception {
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        ResultSet rs = mock(ResultSet.class);
        when(rs.next()).thenReturn(true, true, false);
        when(rs.getString("TABLE_TYPE")).thenReturn("SYNONYM", "TABLE");

        assertTrue(invokeEligible(mockConnection(metaData, rs), "SCOTT", "EMP"));
    }

    @Test
    @DisplayName("只有 SYNONYM：不注入")
    void tableTypeSynonymOnly_isNotEligible() throws Exception {
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        ResultSet rs = mock(ResultSet.class);
        when(rs.next()).thenReturn(true, false);
        when(rs.getString("TABLE_TYPE")).thenReturn("SYNONYM");

        assertFalse(invokeEligible(mockConnection(metaData, rs), "SCOTT", "EMP_SYN"));
    }

    @Test
    @DisplayName("元数据查询抛 SQLException：吞掉异常并返回 false")
    void metadataThrowsSqlException_isNotEligible() throws Exception {
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        Connection conn = mock(Connection.class);
        when(conn.getMetaData()).thenReturn(metaData);
        when(conn.getSchema()).thenReturn("APP");
        when(metaData.getTables(any(), any(), any(), any())).thenThrow(new SQLException("metadata boom"));

        assertFalse(invokeEligible(conn, null, "EMP"));
    }

    @Test
    @DisplayName("表名为 null / 空白：直接返回 false 且不查询元数据")
    void blankTable_isNotEligibleWithoutMetadataLookup() throws Exception {
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        Connection conn = mock(Connection.class);
        when(conn.getMetaData()).thenReturn(metaData);

        assertFalse(invokeEligible(conn, null, null));
        assertFalse(invokeEligible(conn, null, ""));
        assertFalse(invokeEligible(conn, null, "   "));

        verify(metaData, never()).getTables(any(), any(), any(), any());
    }

    // @AI-Begin Wc8Ks 20261209 Claude Code
    @Test
    @DisplayName("getSchema 抛 SQLFeatureNotSupportedException：降级到登录用户名后仍判定为基表")
    void getSchemaUnsupported_fallsBackToUserName_isEligible() throws Exception {
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        ResultSet rs = mock(ResultSet.class);
        when(rs.next()).thenReturn(true, false);
        when(rs.getString("TABLE_TYPE")).thenReturn("TABLE");
        when(metaData.getUserName()).thenReturn("SCOTT");
        when(metaData.getTables(any(), any(), any(), any())).thenReturn(rs);

        Connection conn = mock(Connection.class);
        when(conn.getMetaData()).thenReturn(metaData);
        when(conn.getSchema()).thenThrow(new SQLFeatureNotSupportedException());

        assertTrue(invokeEligible(conn, null, "EMP"));
        // 证明确实回退到登录用户名作为 schemaPattern
        verify(metaData).getTables(isNull(), eq("SCOTT"), eq("EMP"), isNull());
    }
    // @AI-End Wc8Ks 20261209 Claude Code

    // @AI-Begin Xd4Pv 20261209 Claude Code
    @Test
    @DisplayName("getSchema 与 getUserName 均不支持：按跨 schema 搜索仍判定为基表")
    void schemaAndUserNameUnsupported_fallsBackToCrossSchema_isEligible() throws Exception {
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        ResultSet rs = mock(ResultSet.class);
        when(rs.next()).thenReturn(true, false);
        when(rs.getString("TABLE_TYPE")).thenReturn("TABLE");
        when(metaData.getUserName()).thenThrow(new SQLFeatureNotSupportedException());
        when(metaData.getTables(any(), any(), any(), any())).thenReturn(rs);

        Connection conn = mock(Connection.class);
        when(conn.getMetaData()).thenReturn(metaData);
        when(conn.getSchema()).thenThrow(new SQLFeatureNotSupportedException());

        assertTrue(invokeEligible(conn, null, "EMP"));
        // 两级都降级后 schemaPattern 为 null，走跨 schema 搜索
        verify(metaData).getTables(isNull(), isNull(), eq("EMP"), isNull());
    }
    // @AI-End Xd4Pv 20261209 Claude Code

    // @AI-Begin Ye6Jq 20261209 Claude Code
    @Test
    @DisplayName("getSchema 抛 AbstractMethodError：不向上抛且继续用登录用户名判定")
    void getSchemaAbstractMethodError_doesNotPropagate_isEligible() throws Exception {
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        ResultSet rs = mock(ResultSet.class);
        when(rs.next()).thenReturn(true, false);
        when(rs.getString("TABLE_TYPE")).thenReturn("TABLE");
        when(metaData.getUserName()).thenReturn("SCOTT");
        when(metaData.getTables(any(), any(), any(), any())).thenReturn(rs);

        Connection conn = mock(Connection.class);
        when(conn.getMetaData()).thenReturn(metaData);
        when(conn.getSchema()).thenThrow(new AbstractMethodError("getSchema not implemented"));

        assertTrue(invokeEligible(conn, null, "EMP"));
        verify(metaData).getTables(isNull(), eq("SCOTT"), eq("EMP"), isNull());
    }
    // @AI-End Ye6Jq 20261209 Claude Code
}
// @AI-End Nq9Fb 20261209 Claude Code
