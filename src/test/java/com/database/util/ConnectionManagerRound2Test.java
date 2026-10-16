package com.database.util;

import com.database.dto.ConnectionDTO;
import com.database.enums.DatabaseType;
import com.database.util.ConnectionManager.ConnectionWrapper;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// @AI-Begin p7Kx9 20260929 Claude Code
/**
 * JDBC 修复第二轮（对抗式复核回归）单测。
 * 覆盖九类根问题：
 * 1. 瞬态通信故障的缓存自愈（evictCachedConnection）不能写删除墓碑；
 * 2. getConnection 失效路径的条件 remove 不能顶掉并发重建的新 wrapper；
 * 3. cleanup isActive 探测 TOCTOU：探测期间启动的查询不能被误杀；
 * 4. 同语句重执行后关闭旧结果集不能幻减计数或清空新结果槽；
 * 5. cleanup 探测期间 wrapper 被并发重建时不能盲删新 wrapper；
 * 6. getGeneratedKeys 返回跟踪代理且与当前结果集独立；
 * 7. getMoreResults(KEEP_CURRENT_RESULT) 必须保留旧结果集；
 * 8. DatabaseMetaData 路径的结果集同样在途跟踪；
 * 9. 删除墓碑存储必须有界（Caffeine）。
 */
class ConnectionManagerRound2Test {

    private final ConnectionManager cm = new ConnectionManager();
    private final Connection physical = mock(Connection.class);
    private final Statement physicalStmt = mock(Statement.class);
    private final ConnectionWrapper wrapper = new ConnectionWrapper(physical);

    @SuppressWarnings("unchecked")
    private Map<Long, ConnectionWrapper> cache() throws Exception {
        Field field = ConnectionManager.class.getDeclaredField("connectionCache");
        field.setAccessible(true);
        return (Map<Long, ConnectionWrapper>) field.get(cm);
    }

    private ConnectionDTO minimalDto() {
        ConnectionDTO dto = new ConnectionDTO();
        dto.setDatabaseType("mysql");
        dto.setHost("10.255.255.1");
        dto.setPort(3306);
        dto.setDatabase("db");
        dto.setUsername("u");
        dto.setPassword("p");
        dto.setName("x");
        return dto;
    }

    private void markLongIdle() throws Exception {
        Field field = ConnectionWrapper.class.getDeclaredField("lastAccessTime");
        field.setAccessible(true);
        ((java.util.concurrent.atomic.AtomicLong) field.get(wrapper)).set(0L);
    }

    private void runCleanup() throws Exception {
        Method method = ConnectionManager.class.getDeclaredMethod("cleanupInvalidConnections");
        method.setAccessible(true);
        method.invoke(cm);
    }

    @Test
    void evictCachedConnection_removesAndCloses_butWritesNoTombstone() throws Exception {
        when(physical.isClosed()).thenReturn(false);
        cache().put(7L, wrapper);

        cm.evictCachedConnection(7L);

        assertFalse(cache().containsKey(7L), "缓存自愈必须摘除坏 wrapper");
        verify(physical).close();
        // 瞬态故障路径不能写删除墓碑：下次取连接必须允许惰性重建
        Field field = ConnectionManager.class.getDeclaredField("jdbcDeleteTombstones");
        field.setAccessible(true);
        com.github.benmanes.caffeine.cache.Cache<Long, Boolean> tombstones =
                (com.github.benmanes.caffeine.cache.Cache<Long, Boolean>) field.get(cm);
        assertEquals(null, tombstones.getIfPresent(7L),
                "通信故障自愈不能留下删除墓碑把存活配置封死");
    }

    @Test
    void getConnection_whenInvalidWrapperReplacedConcurrently_keepsNewWrapper() throws Exception {
        Connection physical2 = mock(Connection.class);
        when(physical.isClosed()).thenReturn(false);
        // isValid 阻塞窗口内，另一线程已完成删旧建新
        when(physical.isValid(3)).thenAnswer(inv -> {
            cache().put(7L, new ConnectionWrapper(physical2));
            return Boolean.FALSE;
        });
        cache().put(7L, wrapper);

        Connection result = cm.getConnection(7L, minimalDto(), DatabaseType.MYSQL);

        // 返回的必须是新 wrapper 的代理：经其调用落在 physical2 上
        result.isClosed();
        verify(physical2).isClosed();
        verify(physical2, never()).close();
        // 旧的坏物理连接由检测线程自行关闭
        verify(physical).close();
    }

    @Test
    void cleanup_whenQueryStartsDuringProbe_skipsRemoval() throws Exception {
        when(physical.isClosed()).thenReturn(false);
        // isActive 检查之后、isValid 探测期间长查询恰好启动
        when(physical.isValid(1)).thenAnswer(inv -> {
            wrapper.enterUse();
            return Boolean.FALSE;
        });
        cache().put(7L, wrapper);
        markLongIdle();

        runCleanup();

        assertTrue(cache().containsKey(7L), "探测期间启动的在途查询不能被清理");
        verify(physical, never()).close();
        assertTrue(wrapper.isActive());
        wrapper.exitUse();
    }

    @Test
    void reExecuteStatement_closeOldRs_keepsCountAndNewRsSlot() throws Exception {
        ResultSet physicalRs1 = mock(ResultSet.class);
        ResultSet physicalRs2 = mock(ResultSet.class);
        when(physical.isClosed()).thenReturn(false);
        when(physical.createStatement()).thenReturn(physicalStmt);
        when(physicalStmt.executeQuery("Q1")).thenReturn(physicalRs1);
        when(physicalStmt.executeQuery("Q2")).thenReturn(physicalRs2);
        cache().put(7L, wrapper);

        Connection tracked = cm.trackedConnection(wrapper);
        Statement trackedStmt = tracked.createStatement();
        ResultSet rs1 = trackedStmt.executeQuery("Q1");
        ResultSet rs2 = trackedStmt.executeQuery("Q2");

        // 关闭旧代理（try-with-resources 清理残留引用是合法幂等操作）
        rs1.close();

        assertTrue(wrapper.isActive(), "旧 RS 关闭不能幻减新 RS 的在途计数");
        // 语句当前结果槽仍指向 rs2
        ResultSet current = trackedStmt.getResultSet();
        current.next();
        verify(physicalRs2).next();
        verify(physicalRs1, never()).next();
        rs2.close();
    }

    @Test
    void cleanup_whenWrapperReplacedDuringProbe_keepsNewWrapper() throws Exception {
        Connection physical2 = mock(Connection.class);
        when(physical.isClosed()).thenReturn(false);
        // isValid 探测窗口内并发请求已重建出新 wrapper
        when(physical.isValid(1)).thenAnswer(inv -> {
            cache().put(7L, new ConnectionWrapper(physical2));
            return Boolean.FALSE;
        });
        cache().put(7L, wrapper);
        markLongIdle();

        runCleanup();

        assertTrue(cache().containsKey(7L), "条件 remove 失败时不能盲删并发重建的 wrapper");
        verify(physical2, never()).close();
        // 旧坏连接由清理线程关闭
        verify(physical).close();
    }

    @Test
    void getGeneratedKeys_returnsTrackedRs_independentFromCurrent() throws Exception {
        ResultSet physicalGk = mock(ResultSet.class);
        when(physical.isClosed()).thenReturn(false);
        when(physical.createStatement()).thenReturn(physicalStmt);
        when(physicalStmt.getGeneratedKeys()).thenReturn(physicalGk);
        cache().put(7L, wrapper);

        Connection tracked = cm.trackedConnection(wrapper);
        Statement trackedStmt = tracked.createStatement();
        ResultSet gk = trackedStmt.getGeneratedKeys();

        assertTrue(java.lang.reflect.Proxy.isProxyClass(gk.getClass()),
                "生成键结果集必须是跟踪代理而非裸物理 RS");
        assertTrue(wrapper.isActive());
        gk.close();
        assertFalse(wrapper.isActive(), "关闭生成键 RS 必须归还在途计数");
    }

    @Test
    void getMoreResults_keepCurrentResult_preservesOldRs() throws Exception {
        ResultSet physicalRs1 = mock(ResultSet.class);
        ResultSet physicalRs2 = mock(ResultSet.class);
        when(physical.isClosed()).thenReturn(false);
        when(physical.createStatement()).thenReturn(physicalStmt);
        when(physicalStmt.executeQuery(anyString())).thenReturn(physicalRs1);
        when(physicalStmt.getMoreResults(Statement.KEEP_CURRENT_RESULT)).thenReturn(true);
        when(physicalStmt.getResultSet()).thenReturn(physicalRs2);
        cache().put(7L, wrapper);

        Connection tracked = cm.trackedConnection(wrapper);
        Statement trackedStmt = tracked.createStatement();
        ResultSet rs1 = trackedStmt.executeQuery("Q1");
        boolean more = trackedStmt.getMoreResults(Statement.KEEP_CURRENT_RESULT);

        assertTrue(more);
        verify(physicalRs1, never()).close();
        // 新旧两个结果集都在途
        assertTrue(wrapper.isActive());
        ResultSet current = trackedStmt.getResultSet();
        current.next();
        verify(physicalRs2).next();

        rs1.close();
        current.close();
        assertFalse(wrapper.isActive());
    }

    @Test
    void metadataResults_areTrackedUntilClosed() throws Exception {
        DatabaseMetaData physicalMeta = mock(DatabaseMetaData.class);
        ResultSet physicalMetaRs = mock(ResultSet.class);
        when(physical.isClosed()).thenReturn(false);
        when(physical.getMetaData()).thenReturn(physicalMeta);
        when(physicalMeta.getTables(any(), any(), any(), any())).thenReturn(physicalMetaRs);
        cache().put(7L, wrapper);

        Connection tracked = cm.trackedConnection(wrapper);
        DatabaseMetaData trackedMeta = (DatabaseMetaData) tracked.getMetaData();
        ResultSet rs = trackedMeta.getTables(null, null, "T", null);

        assertTrue(java.lang.reflect.Proxy.isProxyClass(rs.getClass()));
        assertTrue(wrapper.isActive(), "元数据取数期间必须计入在途");
        rs.close();
        assertFalse(wrapper.isActive());
    }

    @Test
    void tombstoneStore_isBoundedCaffeineCache() throws Exception {
        Field field = ConnectionManager.class.getDeclaredField("jdbcDeleteTombstones");
        field.setAccessible(true);
        Object store = field.get(cm);

        assertTrue(store instanceof com.github.benmanes.caffeine.cache.Cache,
                "墓碑必须使用有界缓存，不能是无界永久 Set");
    }
}
// @AI-End p7Kx9 20260929 Claude Code
