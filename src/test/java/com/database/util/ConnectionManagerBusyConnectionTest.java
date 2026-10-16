package com.database.util;

import com.database.util.ConnectionManager.ConnectionWrapper;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// @AI-Begin p3Xq7 20260929 Claude Code
/**
 * 空闲清理误杀在途长查询缺陷单测。
 * 背景：清理任务对空闲超过 30 分钟的 wrapper 执行 isValid(1)；长 SQL 执行期间
 * lastAccessTime 不更新（旧代码无在途态跟踪），运行超 30 分钟的查询被当成“空闲”。
 * 而 isValid 探测需要占用同一条物理连接，连接被长查询占用时探测超时返回 false，
 * 清理随即关闭 socket，业务查询被意外掐断。
 * 本测试验证：语句执行中、结果集打开中清理必须整体跳过（不探测、不移除）；
 * 操作结束后正常的空闲探测/保留行为恢复。
 */
class ConnectionManagerBusyConnectionTest {

    private final ConnectionManager cm = new ConnectionManager();
    private final Connection physical = mock(Connection.class);
    private final Statement physicalStmt = mock(Statement.class);
    private final ConnectionWrapper wrapper = new ConnectionWrapper(physical);

    private void seedCache() throws Exception {
        cache().put(7L, wrapper);
    }

    @SuppressWarnings("unchecked")
    private Map<Long, ConnectionWrapper> cache() throws Exception {
        Field field = ConnectionManager.class.getDeclaredField("connectionCache");
        field.setAccessible(true);
        return (Map<Long, ConnectionWrapper>) field.get(cm);
    }

    /** 把 wrapper 伪装成空闲超过 30 分钟，必须在 tracked 连接创建之后调用。 */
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
    void cleanup_whileStatementExecuting_skipsWithoutProbing() throws Exception {
        when(physical.isClosed()).thenReturn(false);
        when(physical.createStatement()).thenReturn(physicalStmt);
        // 关键：只要清理发起 isValid 探测，就会得到“无效”从而误杀；不探测才是正确行为
        when(physical.isValid(1)).thenReturn(false);
        seedCache();

        Connection tracked = cm.trackedConnection(wrapper);
        Statement trackedStmt = tracked.createStatement();

        when(physicalStmt.execute(anyString())).thenAnswer(inv -> {
            markLongIdle();
            runCleanup(); // 语句执行期间触发清理
            return Boolean.FALSE;
        });
        trackedStmt.execute("select long running query");

        assertTrue(cache().containsKey(7L), "语句执行中清理不能移除 wrapper");
        verify(physical, never()).isValid(1);
        verify(physical, never()).close();
    }

    @Test
    void cleanup_whileResultSetOpen_skipsWithoutProbing() throws Exception {
        ResultSet physicalRs = mock(ResultSet.class);
        when(physical.isClosed()).thenReturn(false);
        when(physical.createStatement()).thenReturn(physicalStmt);
        when(physicalStmt.executeQuery(anyString())).thenReturn(physicalRs);
        when(physical.isValid(1)).thenReturn(false);
        seedCache();

        Connection tracked = cm.trackedConnection(wrapper);
        Statement trackedStmt = tracked.createStatement();
        markLongIdle();

        ResultSet trackedRs = trackedStmt.executeQuery("select streaming cursor");
        runCleanup(); // 结果集仍打开（流式导出可能持续数分钟），清理必须跳过

        assertTrue(cache().containsKey(7L), "结果集打开中清理不能移除 wrapper");
        verify(physical, never()).isValid(1);

        trackedRs.close();
        runCleanup(); // 关闭后探测恢复：isValid=false → 按正常流程清理掉
        assertFalse(cache().containsKey(7L), "结果集关闭后空闲失效连接必须能被正常清理");
    }

    @Test
    void cleanup_whenIdleButValid_retainsConnection() throws Exception {
        when(physical.isClosed()).thenReturn(false);
        when(physical.isValid(1)).thenReturn(true);
        seedCache();
        markLongIdle();

        runCleanup();

        assertTrue(cache().containsKey(7L), "空闲但仍然有效的连接必须保留");
        verify(physical).isValid(1);
    }
}
// @AI-End p3Xq7 20260929 Claude Code
