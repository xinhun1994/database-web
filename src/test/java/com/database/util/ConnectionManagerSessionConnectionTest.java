package com.database.util;

import com.database.dto.ConnectionDTO;
import com.database.enums.DatabaseType;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// @AI-Begin S3sT1 20261016 Claude Code
/**
 * ConnectionManager 页签会话连接单测：验证同一保存连接被多个查询页签使用时，
 * 各页签按 (connectionId, sessionId) 持有独立物理连接，事务互不干扰；
 * 配置删除级联关闭该连接的全部会话；会话连接脏标记在复用前回滚清理；
 * 单个会话故障摘除不影响同连接其他会话。
 * 反射注入 sessionConnectionCache，无需 Spring 容器与真实数据库。
 */
class ConnectionManagerSessionConnectionTest {

    /** 反射构造 ConnectionWrapper 并放入会话缓存 */
    @SuppressWarnings("unchecked")
    private static Object putSessionWrapper(ConnectionManager cm, String key, Connection conn) throws Exception {
        Class<?> wrapperClass = Class.forName("com.database.util.ConnectionManager$ConnectionWrapper");
        Constructor<?> ctor = wrapperClass.getDeclaredConstructor(Connection.class);
        ctor.setAccessible(true);
        Object wrapper = ctor.newInstance(conn);
        Field cacheField = ConnectionManager.class.getDeclaredField("sessionConnectionCache");
        cacheField.setAccessible(true);
        Map<String, Object> cache = (Map<String, Object>) cacheField.get(cm);
        cache.put(key, wrapper);
        return wrapper;
    }

    /** 反射构造 ConnectionWrapper 并放入共享缓存 */
    @SuppressWarnings("unchecked")
    private static void putSharedWrapper(ConnectionManager cm, Long id, Connection conn) throws Exception {
        Class<?> wrapperClass = Class.forName("com.database.util.ConnectionManager$ConnectionWrapper");
        Constructor<?> ctor = wrapperClass.getDeclaredConstructor(Connection.class);
        ctor.setAccessible(true);
        Object wrapper = ctor.newInstance(conn);
        Field cacheField = ConnectionManager.class.getDeclaredField("connectionCache");
        cacheField.setAccessible(true);
        Map<Long, Object> cache = (Map<Long, Object>) cacheField.get(cm);
        cache.put(id, wrapper);
    }

    private static Connection mockValidConnection() throws SQLException {
        Connection conn = mock(Connection.class);
        when(conn.isClosed()).thenReturn(false);
        when(conn.isValid(anyInt())).thenReturn(true);
        return conn;
    }

    @Test
    void getSessionConnection_sameSession_reusesSamePhysicalAndSkipsSharedCache() throws Exception {
        ConnectionManager cm = new ConnectionManager();
        Connection connA = mockValidConnection();
        putSessionWrapper(cm, "7@qs-a", connA);

        ConnectionDTO dto = mock(ConnectionDTO.class);
        Connection result = cm.getSessionConnection(7L, "qs-a", dto, DatabaseType.POSTGRESQL);
        // 返回在途跟踪代理：经代理调用验证其背在该会话自己的物理连接上
        result.getAutoCommit();
        verify(connA, times(1)).getAutoCommit();

        // 共享缓存不应被触碰（不会与对象浏览等其他功能共用物理连接）
        Field sharedField = ConnectionManager.class.getDeclaredField("connectionCache");
        sharedField.setAccessible(true);
        assertTrue(((Map<?, ?>) sharedField.get(cm)).isEmpty(), "会话路径不得写入共享缓存");
    }

    @Test
    void getSessionConnection_differentSessions_eachBackedByOwnPhysical() throws Exception {
        ConnectionManager cm = new ConnectionManager();
        Connection connA = mockValidConnection();
        Connection connB = mockValidConnection();
        putSessionWrapper(cm, "7@qs-a", connA);
        putSessionWrapper(cm, "7@qs-b", connB);

        ConnectionDTO dto = mock(ConnectionDTO.class);
        Connection resultA = cm.getSessionConnection(7L, "qs-a", dto, DatabaseType.POSTGRESQL);
        Connection resultB = cm.getSessionConnection(7L, "qs-b", dto, DatabaseType.POSTGRESQL);

        assertNotSame(resultA, resultB, "不同页签会话必须返回不同连接代理");
        resultA.getAutoCommit();
        resultB.getAutoCommit();
        verify(connA, times(1)).getAutoCommit();
        verify(connB, times(1)).getAutoCommit();
    }

    @Test
    void closeConnection_cascadesToAllSessionsOfThatConnection() throws Exception {
        ConnectionManager cm = new ConnectionManager();
        Connection shared = mockValidConnection();
        Connection connA = mockValidConnection();
        Connection connB = mockValidConnection();
        Connection connC = mockValidConnection();
        putSharedWrapper(cm, 7L, shared);
        putSessionWrapper(cm, "7@qs-a", connA);
        putSessionWrapper(cm, "7@qs-b", connB);
        putSessionWrapper(cm, "8@qs-c", connC);

        cm.closeConnection(7L);

        verify(shared, times(1)).close();
        verify(connA, times(1)).close();
        verify(connB, times(1)).close();
        verify(connC, never()).close();
    }

    @Test
    void markSessionConnectionDirty_nextUse_rollsBackOnce() throws Exception {
        ConnectionManager cm = new ConnectionManager();
        Connection connA = mockValidConnection();
        putSessionWrapper(cm, "7@qs-a", connA);

        cm.markSessionConnectionDirty(7L, "qs-a");
        ConnectionDTO dto = mock(ConnectionDTO.class);
        cm.getSessionConnection(7L, "qs-a", dto, DatabaseType.POSTGRESQL);
        verify(connA, times(1)).rollback();

        // 再次复用：脏标志已清，不再回滚（保护该会话正常的未提交事务）
        cm.getSessionConnection(7L, "qs-a", dto, DatabaseType.POSTGRESQL);
        verify(connA, times(1)).rollback();
    }

    @Test
    void evictSessionConnection_removesOnlyThatSession() throws Exception {
        ConnectionManager cm = new ConnectionManager();
        Connection connA = mockValidConnection();
        Connection connB = mockValidConnection();
        putSessionWrapper(cm, "7@qs-a", connA);
        putSessionWrapper(cm, "7@qs-b", connB);

        cm.evictSessionConnection(7L, "qs-a");
        verify(connA, times(1)).close();

        // 同连接的其他会话不受影响，仍可复用
        ConnectionDTO dto = mock(ConnectionDTO.class);
        Connection resultB = cm.getSessionConnection(7L, "qs-b", dto, DatabaseType.POSTGRESQL);
        resultB.getAutoCommit();
        verify(connB, times(1)).getAutoCommit();
        verify(connB, never()).close();
    }
}
// @AI-End S3sT1 20261016 Claude Code
