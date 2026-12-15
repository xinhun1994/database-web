package com.database.service.impl;

import com.database.dto.GuardResult;
import com.database.dto.QueryDTO;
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
import org.mockito.ArgumentCaptor;

import java.sql.Connection;
import java.sql.Statement;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// @AI-Begin Q7dM2 20261215 Claude Code
/**
 * QueryServiceImpl#executeUpdate 达梦/Oracle PL/SQL 块处理单测：
 * 块末尾的 / 分隔符必须剥离且保留 END; 分号；普通 SQL 仍只剥离末尾分号。
 * 全部使用 Mockito 假连接，不依赖真实数据库。
 */
class QueryServiceImplDmPlSqlTest {

    private static final String DM_BLOCK_WITH_SLASH = "declare\n  v number;\nbegin\n  v := 1;\nend;\n/";
    private static final String DM_BLOCK_EXPECTED = "declare\n  v number;\nbegin\n  v := 1;\nend;";

    /** 通过公开 executeUpdate 执行给定 SQL，返回最终传给 Statement.executeUpdate 的 SQL */
    private static String executeAndCaptureSql(String dbTypeCode, String rawSql) throws Exception {
        DatabaseType dbType = DatabaseType.fromCode(dbTypeCode);
        ConnectionConfigRepository repo = mock(ConnectionConfigRepository.class);
        ConnectionConfig config = mock(ConnectionConfig.class);
        when(config.getDatabaseType()).thenReturn(dbTypeCode);
        when(repo.findById(1L)).thenReturn(Optional.of(config));

        ConnectionManager cm = mock(ConnectionManager.class);
        Connection conn = mock(Connection.class);
        Statement stmt = mock(Statement.class);
        when(cm.getConnection(eq(1L), any(), eq(dbType))).thenReturn(conn);
        when(cm.createStatementWithTimeout(eq(conn), eq(dbType))).thenReturn(stmt);
        when(stmt.executeUpdate(anyString())).thenReturn(1);

        SqlGuardService guardService = mock(SqlGuardService.class);
        when(guardService.inspect(anyString(), eq(config))).thenReturn(mock(GuardResult.class));
        SystemSettingsService settings = mock(SystemSettingsService.class);
        when(settings.getLong(anyString(), anyLong())).thenReturn(2000L);

        QueryServiceImpl service = new QueryServiceImpl(
                repo, cm, mock(QueryHistoryService.class), guardService,
                mock(MaskingService.class), mock(SlowQueryLogRepository.class), settings);

        QueryDTO dto = new QueryDTO();
        dto.setConnectionId(1L);
        dto.setSql(rawSql);

        assertEquals(1, service.executeUpdate(dto));

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(stmt).executeUpdate(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("达梦 PL/SQL 块末尾带 /：剥离 / 并保留 END; 分号")
    void executeUpdate_dmPlSqlBlockWithSlash_stripsSlashAndKeepsEndSemicolon() throws Exception {
        String executed = executeAndCaptureSql("dm", DM_BLOCK_WITH_SLASH);

        assertFalse(executed.endsWith("/"), "末尾的 / 分隔符不应传给达梦驱动");
        assertTrue(executed.toUpperCase().endsWith("END;"), "达梦 PL/SQL 块必须保留 END; 分号");
        assertEquals(DM_BLOCK_EXPECTED, executed);
    }

    @Test
    @DisplayName("达梦 PL/SQL 块末尾无 /：保留 END; 分号不被误删")
    void executeUpdate_dmPlSqlBlockWithoutSlash_keepsEndSemicolon() throws Exception {
        String executed = executeAndCaptureSql("dm", DM_BLOCK_EXPECTED);

        assertEquals(DM_BLOCK_EXPECTED, executed);
        assertTrue(executed.toUpperCase().endsWith("END;"));
    }

    @Test
    @DisplayName("Oracle PL/SQL 块末尾带 /：行为保持不变")
    void executeUpdate_oraclePlSqlBlockWithSlash_stripsSlashAndKeepsEndSemicolon() throws Exception {
        String executed = executeAndCaptureSql("oracle", DM_BLOCK_WITH_SLASH);

        assertFalse(executed.endsWith("/"));
        assertTrue(executed.toUpperCase().endsWith("END;"));
        assertEquals(DM_BLOCK_EXPECTED, executed);
    }

    @Test
    @DisplayName("普通 SQL：MySQL/PostgreSQL/GaussDB 仍只剥离末尾分号")
    void executeUpdate_nonOracleNonDmPlainSql_stripsOnlyTrailingSemicolon() throws Exception {
        String rawSql = "update emp set name = 'x';";
        String expected = "update emp set name = 'x'";
        for (String dbTypeCode : new String[]{"mysql", "postgresql", "gaussdb"}) {
            String executed = executeAndCaptureSql(dbTypeCode, rawSql);
            assertEquals(expected, executed, dbTypeCode + " 普通 SQL 处理行为应保持不变");
        }
    }
}
// @AI-End Q7dM2 20261215 Claude Code
