package com.database.service.impl;

import com.database.enums.DatabaseType;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// @AI-Begin T9rKf 20261019 DSH
/**
 * 存储过程 DDL 生成测试：达梦上 ALL_SOURCE 可能取不到源码 / schema 为空导致 OWNER = NULL 恒不命中，
 * 因此必须优先 DBMS_METADATA.GET_DDL('PROCEDURE', ...)（用户实测可用），失败再回退 ALL_SOURCE。
 * 通过反射调用私有方法，mock JDBC，无需真实数据库。
 */
class ProcedureDdlDbmsMetadataTest {

    private static final String METADATA_DDL =
            "CREATE OR REPLACE PROCEDURE PRO_BDG002 AS\nBEGIN\n  NULL;\nEND;";
    private static final String NOT_FOUND_HINT = "存储过程不存在";

    private static String invokeGenerateProcedureDdl(Connection conn, DatabaseType dbType, String schema, String procedureName)
            throws Exception {
        DatabaseObjectServiceImpl service = new DatabaseObjectServiceImpl(null, null);
        Method m = DatabaseObjectServiceImpl.class.getDeclaredMethod(
                "generateProcedureDdl", Connection.class, DatabaseType.class, String.class, String.class);
        m.setAccessible(true);
        return (String) m.invoke(service, conn, dbType, schema, procedureName);
    }

    private static ResultSet mockResultSet(String ddl, boolean hasRow) throws SQLException {
        ResultSet rs = mock(ResultSet.class);
        when(rs.next()).thenReturn(hasRow);
        when(rs.getString(anyInt())).thenReturn(ddl);
        when(rs.getString(anyString())).thenReturn(ddl);
        return rs;
    }

    @Test
    void dm_procedureDdl_prefersDbmsMetadataWhenAllSourceEmpty() throws Exception {
        ResultSet metadataRs = mockResultSet(METADATA_DDL, true);
        ResultSet allSourceRs = mockResultSet(null, false);
        Connection conn = mock(Connection.class);
        PreparedStatement metadataPs = mock(PreparedStatement.class);
        PreparedStatement allSourcePs = mock(PreparedStatement.class);
        when(metadataPs.executeQuery()).thenReturn(metadataRs);
        when(allSourcePs.executeQuery()).thenReturn(allSourceRs);
        when(conn.prepareStatement(contains("DBMS_METADATA"))).thenReturn(metadataPs);
        when(conn.prepareStatement(contains("ALL_SOURCE"))).thenReturn(allSourcePs);

        String ddl = invokeGenerateProcedureDdl(conn, DatabaseType.DM, "SYSDBA", "PRO_BDG002");

        assertTrue(ddl.contains("CREATE OR REPLACE PROCEDURE"), "应返回 DBMS_METADATA 的完整建过程语句");
        assertTrue(ddl.contains("PRO_BDG002"), "DDL 中应包含存储过程名");
        assertFalse(ddl.contains(NOT_FOUND_HINT), "不应提示存储过程不存在");
    }

    @Test
    void dm_procedureDdl_fallsBackToAllSourceWhenMetadataFails() throws Exception {
        PreparedStatement metadataPs = mock(PreparedStatement.class);
        when(metadataPs.executeQuery()).thenThrow(new SQLException("DM DBMS_METADATA 不可用"));
        ResultSet allSourceRs = mock(ResultSet.class);
        when(allSourceRs.next()).thenReturn(true, false);
        when(allSourceRs.getString("TEXT")).thenReturn("CREATE OR REPLACE PROCEDURE P1 AS BEGIN NULL; END;");
        PreparedStatement allSourcePs = mock(PreparedStatement.class);
        when(allSourcePs.executeQuery()).thenReturn(allSourceRs);

        Connection conn = mock(Connection.class);
        when(conn.prepareStatement(contains("DBMS_METADATA"))).thenReturn(metadataPs);
        when(conn.prepareStatement(contains("ALL_SOURCE"))).thenReturn(allSourcePs);

        String ddl = invokeGenerateProcedureDdl(conn, DatabaseType.DM, "SYSDBA", "P1");

        assertTrue(ddl.contains("PROCEDURE P1"), "回退路径应返回 ALL_SOURCE 拼接的源码");
    }

    @Test
    void dm_procedureDdl_withoutSchema_doesNotFilterByOwner() throws Exception {
        List<String> capturedSql = new ArrayList<>();
        Connection conn = mock(Connection.class);
        when(conn.prepareStatement(anyString())).thenAnswer(invocation -> {
            String sql = invocation.getArgument(0);
            capturedSql.add(sql);
            PreparedStatement ps = mock(PreparedStatement.class);
            ResultSet rs = mockResultSet(null, false);
            when(ps.executeQuery()).thenReturn(rs);
            return ps;
        });

        String ddl = invokeGenerateProcedureDdl(conn, DatabaseType.DM, null, "PRO_BDG002");

        ArgumentCaptor<String> unused = ArgumentCaptor.forClass(String.class);
        verify(conn, org.mockito.Mockito.atLeastOnce()).prepareStatement(unused.capture());
        assertTrue(capturedSql.stream().noneMatch(sql -> sql.contains("OWNER")),
                "schema 为空时不应带 OWNER 过滤，否则 OWNER = NULL 恒不命中");
        assertTrue(capturedSql.stream().anyMatch(sql -> sql.contains("DBMS_METADATA")),
                "应优先尝试 DBMS_METADATA.GET_DDL");
        assertEquals("-- 存储过程不存在或无法获取存储过程定义", ddl);
    }

    @Test
    void oracle_procedureDdl_prefersDbmsMetadata() throws Exception {
        ResultSet metadataRs = mockResultSet(METADATA_DDL, true);
        ResultSet allSourceRs = mockResultSet(null, false);
        Connection conn = mock(Connection.class);
        PreparedStatement metadataPs = mock(PreparedStatement.class);
        PreparedStatement allSourcePs = mock(PreparedStatement.class);
        when(metadataPs.executeQuery()).thenReturn(metadataRs);
        when(allSourcePs.executeQuery()).thenReturn(allSourceRs);
        when(conn.prepareStatement(contains("DBMS_METADATA"))).thenReturn(metadataPs);
        when(conn.prepareStatement(contains("ALL_SOURCE"))).thenReturn(allSourcePs);
        when(conn.createStatement()).thenReturn(mock(Statement.class));

        String ddl = invokeGenerateProcedureDdl(conn, DatabaseType.ORACLE, "APP", "PRO_BDG002");

        assertTrue(ddl.contains("CREATE OR REPLACE PROCEDURE"));
        assertFalse(ddl.contains(NOT_FOUND_HINT));
    }
}
// @AI-End T9rKf 20261019 DSH
