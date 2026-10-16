package com.database.service.impl;

import com.database.enums.DatabaseType;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// @AI-Begin q7Xm4 20261016 Claude Code
/**
 * 视图 DDL 生成测试：达梦 DM 的 ALL_VIEWS.TEXT 可能取不到定义，
 * 必须优先使用 DBMS_METADATA.GET_DDL('VIEW', ...)，失败时再回退 ALL_VIEWS。
 * 通过反射调用私有方法，mock JDBC，无需真实数据库。
 */
class ViewDdlDbmsMetadataTest {

    private static final String METADATA_DDL = "CREATE OR REPLACE VIEW \"VW_PAY_ALLOCATION_QUOTA_LOAD\" AS\nSELECT 1 FROM DUAL;";
    private static final String NOT_FOUND_HINT = "视图不存在";

    private static String invokeGenerateViewDdl(Connection conn, DatabaseType dbType, String schema, String viewName) throws Exception {
        DatabaseObjectServiceImpl service = new DatabaseObjectServiceImpl(null, null);
        Method m = DatabaseObjectServiceImpl.class.getDeclaredMethod(
                "generateViewDdl", Connection.class, DatabaseType.class, String.class, String.class);
        m.setAccessible(true);
        return (String) m.invoke(service, conn, dbType, schema, viewName);
    }

    private static ResultSet mockResultSet(String ddl) throws SQLException {
        ResultSet rs = mock(ResultSet.class);
        when(rs.next()).thenReturn(true);
        when(rs.getString(anyInt())).thenReturn(ddl);
        when(rs.getString(anyString())).thenReturn(ddl);
        return rs;
    }

    private static Connection mockConnWithMetadata(ResultSet metadataRs, ResultSet allViewsRs) throws SQLException {
        Connection conn = mock(Connection.class);
        PreparedStatement metadataPs = mock(PreparedStatement.class);
        PreparedStatement allViewsPs = mock(PreparedStatement.class);
        when(metadataPs.executeQuery()).thenReturn(metadataRs);
        when(allViewsPs.executeQuery()).thenReturn(allViewsRs);
        when(conn.prepareStatement(contains("DBMS_METADATA"))).thenReturn(metadataPs);
        when(conn.prepareStatement(contains("ALL_VIEWS"))).thenReturn(allViewsPs);
        when(conn.createStatement()).thenReturn(mock(Statement.class));
        return conn;
    }

    @Test
    void dm_viewDdl_prefersDbmsMetadataWhenAllViewsEmpty() throws Exception {
        // 达梦：DBMS_METADATA 可拿到 DDL，ALL_VIEWS 查询为空（模拟线上问题）
        ResultSet metadataRs = mockResultSet(METADATA_DDL);
        ResultSet allViewsRs = mock(ResultSet.class);
        when(allViewsRs.next()).thenReturn(false);
        Connection conn = mockConnWithMetadata(metadataRs, allViewsRs);

        String ddl = invokeGenerateViewDdl(conn, DatabaseType.DM, null, "VW_PAY_ALLOCATION_QUOTA_LOAD");

        assertTrue(ddl.contains("CREATE OR REPLACE VIEW"), "应返回 DBMS_METADATA 的完整建视图语句");
        assertTrue(ddl.contains("VW_PAY_ALLOCATION_QUOTA_LOAD"), "DDL 中应包含视图名");
        assertFalse(ddl.contains(NOT_FOUND_HINT), "不应再提示视图不存在");
    }

    @Test
    void dm_viewDdl_fallsBackToAllViewsWhenMetadataFails() throws Exception {
        // DBMS_METADATA 抛异常时回退 ALL_VIEWS.TEXT，仍包装为 CREATE OR REPLACE VIEW
        PreparedStatement metadataPs = mock(PreparedStatement.class);
        when(metadataPs.executeQuery()).thenThrow(new SQLException("DM DBMS_METADATA 不可用"));
        PreparedStatement allViewsPs = mock(PreparedStatement.class);
        ResultSet allViewsRs = mock(ResultSet.class);
        when(allViewsRs.next()).thenReturn(true);
        when(allViewsRs.getString(anyInt())).thenReturn("SELECT * FROM t");
        when(allViewsPs.executeQuery()).thenReturn(allViewsRs);
        Connection conn = mock(Connection.class);
        when(conn.prepareStatement(contains("DBMS_METADATA"))).thenReturn(metadataPs);
        when(conn.prepareStatement(contains("ALL_VIEWS"))).thenReturn(allViewsPs);

        String ddl = invokeGenerateViewDdl(conn, DatabaseType.DM, "APP", "VW_TEST");

        assertTrue(ddl.startsWith("CREATE OR REPLACE VIEW"), "回退路径应保持原有的 CREATE OR REPLACE VIEW 包装");
        assertTrue(ddl.contains("SELECT * FROM t"), "应包含 ALL_VIEWS.TEXT 中的视图定义");
    }

    @Test
    void oracle_viewDdl_prefersDbmsMetadata() throws Exception {
        // Oracle 同样优先 DBMS_METADATA（createStatement 设置转换参数）
        ResultSet metadataRs = mockResultSet(METADATA_DDL);
        ResultSet allViewsRs = mock(ResultSet.class);
        when(allViewsRs.next()).thenReturn(false);
        Connection conn = mockConnWithMetadata(metadataRs, allViewsRs);

        String ddl = invokeGenerateViewDdl(conn, DatabaseType.ORACLE, "APP", "VW_TEST");

        assertTrue(ddl.contains("CREATE OR REPLACE VIEW"));
        assertFalse(ddl.contains(NOT_FOUND_HINT));
    }
}
// @AI-End q7Xm4 20261016 Claude Code
