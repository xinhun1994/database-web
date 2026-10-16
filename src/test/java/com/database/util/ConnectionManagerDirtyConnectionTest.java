package com.database.util;

import com.database.dto.ConnectionDTO;
import com.database.enums.DatabaseType;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.sql.Connection;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// @AI-Begin D2mKx 20260804 Claude
/**
 * ConnectionManager 脏连接兜底单测：验证被标记为脏（上次执行失败遗留 aborted 事务）的缓存连接，
 * 在被复用前会自动 rollback 清理，避免下一条 SQL 触发 PostgreSQL 25P02；
 * 同时验证未被标记脏的连接不被 rollback，以尊重手动提交模式下正常的未提交事务。
 * 通过反射构造 ConnectionWrapper 并注入 connectionCache，无需 Spring 容器与真实数据库。
 */
class ConnectionManagerDirtyConnectionTest {

    /** 反射构造 ConnectionWrapper 并放入指定 ConnectionManager 的缓存 */
    @SuppressWarnings("unchecked")
    private static Object putWrapper(ConnectionManager cm, Long id, Connection conn) throws Exception {
        Class<?> wrapperClass = Class.forName("com.database.util.ConnectionManager$ConnectionWrapper");
        Constructor<?> ctor = wrapperClass.getDeclaredConstructor(Connection.class);
        ctor.setAccessible(true);
        Object wrapper = ctor.newInstance(conn);
        Field cacheField = ConnectionManager.class.getDeclaredField("connectionCache");
        cacheField.setAccessible(true);
        Map<Long, Object> cache = (Map<Long, Object>) cacheField.get(cm);
        cache.put(id, wrapper);
        return wrapper;
    }

    @Test
    void getConnection_reusesDirtyConnection_rollsBackAndClearsFlag() throws Exception {
        ConnectionManager cm = new ConnectionManager();
        Connection conn = mock(Connection.class);
        when(conn.isClosed()).thenReturn(false);
        when(conn.isValid(anyInt())).thenReturn(true);
        putWrapper(cm, 7L, conn);

        // 标记为脏：模拟上一条 SQL 失败后事务进入 aborted 状态
        cm.markConnectionDirty(7L);

        ConnectionDTO dto = mock(ConnectionDTO.class);
        Connection result = cm.getConnection(7L, dto, DatabaseType.POSTGRESQL);

        // @AI-Begin q5Np8 20260929 Claude Code
        // 现在返回的是在途跟踪代理而非物理连接本身；经代理调用验证其确实背在同一条物理连接上
        result.getAutoCommit();
        verify(conn, times(1)).getAutoCommit();
        // @AI-End q5Np8 20260929 Claude Code
        // 复用前必须 rollback 清理 aborted 事务
        verify(conn, times(1)).rollback();

        // 再次复用：脏标志已清，不应再次 rollback
        when(conn.isValid(anyInt())).thenReturn(true);
        cm.getConnection(7L, dto, DatabaseType.POSTGRESQL);
        verify(conn, times(1)).rollback();
    }

    @Test
    void getConnection_cleanConnection_notRolledBack() throws Exception {
        ConnectionManager cm = new ConnectionManager();
        Connection conn = mock(Connection.class);
        when(conn.isClosed()).thenReturn(false);
        when(conn.isValid(anyInt())).thenReturn(true);
        putWrapper(cm, 8L, conn);

        // 未标记脏（正常手动提交模式下有未提交事务）
        ConnectionDTO dto = mock(ConnectionDTO.class);
        Connection result = cm.getConnection(8L, dto, DatabaseType.POSTGRESQL);

        // @AI-Begin r3Xk9 20260929 Claude Code
        // 返回跟踪代理；经代理调用验证其背在同一条物理连接上，且不新建
        result.getAutoCommit();
        verify(conn, times(1)).getAutoCommit();
        // @AI-End r3Xk9 20260929 Claude Code
        // 不应 rollback，避免清掉用户未提交的事务
        verify(conn, never()).rollback();
    }
}
// @AI-End D2mKx 20260804 Claude
