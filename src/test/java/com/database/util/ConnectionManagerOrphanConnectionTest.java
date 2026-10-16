package com.database.util;

import com.database.dto.ConnectionDTO;
import com.database.enums.DatabaseType;
import com.database.kafka.KafkaConnectionManager;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.repository.SystemUserRepository;
import com.database.repository.UserConnectionGrantRepository;
import com.database.service.AuthorizationService;
import com.database.service.impl.ConnectionServiceImpl;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.sql.Connection;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// @AI-Begin f8Wm3 20260929 Claude Code
/**
 * JDBC 缓存连接“删除后孤儿”缺陷单测。
 * 背景：ConnectionServiceImpl.delete 是 @Transactional，closeConnection 在事务提交前执行；
 * 并发请求在该窗口仍可能 findById 读到配置行，随后缓存未命中即新建 wrapper 放入已删除 id 下。
 * 旧 closeConnection 与新建路径不互斥、remove 后不复查，孤儿物理连接可能无限期残留
 * （清理任务对 isValid=true 的空闲连接只保留）。
 * 本测试验证：关闭后同 id 再取必须快速失败且绝不新建 wrapper；
 * 同 id 配置重新保存后墓碑被清除。
 */
class ConnectionManagerOrphanConnectionTest {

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

    @SuppressWarnings("unchecked")
    private Map<Long, Object> cache(ConnectionManager cm) throws Exception {
        Field field = ConnectionManager.class.getDeclaredField("connectionCache");
        field.setAccessible(true);
        return (Map<Long, Object>) field.get(cm);
    }

    @SuppressWarnings("unchecked")
    private com.github.benmanes.caffeine.cache.Cache<Long, Boolean> tombstones(ConnectionManager cm)
            throws Exception {
        Field field = ConnectionManager.class.getDeclaredField("jdbcDeleteTombstones");
        field.setAccessible(true);
        return (com.github.benmanes.caffeine.cache.Cache<Long, Boolean>) field.get(cm);
    }

    private boolean hasTombstone(ConnectionManager cm, long id) throws Exception {
        return tombstones(cm).getIfPresent(id) != null;
    }

    private Object newWrapper(Connection physical) throws Exception {
        Class<?> clazz = Class.forName("com.database.util.ConnectionManager$ConnectionWrapper");
        Constructor<?> constructor = clazz.getDeclaredConstructor(Connection.class);
        constructor.setAccessible(true);
        return constructor.newInstance(physical);
    }

    @Test
    void closeConnection_thenGetConnection_failsAndLeavesNoOrphan() throws Exception {
        ConnectionManager cm = new ConnectionManager();
        Connection physical = mock(Connection.class);
        when(physical.isClosed()).thenReturn(false);

        Object wrapper = newWrapper(physical);
        Map<Long, Object> cache = cache(cm);
        cache.put(77L, wrapper);

        cm.closeConnection(77L);

        Exception thrown = assertThrows(java.sql.SQLException.class,
                () -> cm.getConnection(77L, minimalDto(), DatabaseType.MYSQL),
                "已删除 id 的连接请求必须失败，不能在墓碑上新建物理连接");
        assertTrue(thrown.getMessage().contains("删除") || thrown.getMessage().contains("刷新"),
                "异常必须明确指向“配置已删除”语义：" + thrown.getMessage());
        assertTrue(cache.isEmpty(), "墓碑路径绝不能留下新建 wrapper");
        assertTrue(hasTombstone(cm, 77L), "关闭后必须留下墓碑阻止窗口内重建");
        verify(physical).close();
    }

    @Test
    void getConnection_afterClose_neverAttemptsNetwork() throws Exception {
        // 墓碑检查必须先于任何建连尝试：dto 指向不可路由地址，若未先拦截会长时间重试
        ConnectionManager cm = new ConnectionManager();
        cm.closeConnection(88L);

        long start = System.nanoTime();
        assertThrows(java.sql.SQLException.class,
                () -> cm.getConnection(88L, minimalDto(), DatabaseType.MYSQL));
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        assertTrue(elapsedMs < 1000, "墓碑拒绝必须是即时失败，实际 " + elapsedMs + "ms");
    }

    @Test
    void saveNewConnection_sameId_clearsTombstone() throws Exception {
        ConnectionConfigRepository repository = mock(ConnectionConfigRepository.class);
        ConnectionManager cm = new ConnectionManager();
        KafkaConnectionManager kafkaManager = mock(KafkaConnectionManager.class);
        AuthorizationService authService = mock(AuthorizationService.class);
        SystemUserRepository userRepository = mock(SystemUserRepository.class);
        UserConnectionGrantRepository grantRepository = mock(UserConnectionGrantRepository.class);
        ConnectionServiceImpl service = new ConnectionServiceImpl(
                repository, cm, kafkaManager, authService, userRepository, grantRepository);

        when(repository.save(org.mockito.ArgumentMatchers.any(ConnectionConfig.class)))
                .thenAnswer(inv -> {
                    ConnectionConfig c = inv.getArgument(0);
                    c.setId(77L);
                    return c;
                });

        tombstones(cm).put(77L, Boolean.TRUE);
        ConnectionDTO dto = minimalDto();
        service.save(dto);

        assertFalse(hasTombstone(cm, 77L),
                "同 id 配置重新保存后墓碑必须清除，否则该连接永远无法再借出");
    }

    @Test
    void closeConnection_slowPhysicalClose_doesNotHoldMonitor() throws Exception {
        // 模拟对端已宕机：物理 close 阻塞在 TCP 超时上
        ConnectionManager cm = new ConnectionManager();
        Connection physical = mock(Connection.class);
        when(physical.isClosed()).thenReturn(false);
        CountDownLatch closeEntered = new CountDownLatch(1);
        CountDownLatch releaseClose = new CountDownLatch(1);
        doAnswer(inv -> {
            closeEntered.countDown();
            releaseClose.await();
            return null;
        }).when(physical).close();

        Object wrapper = newWrapper(physical);
        cache(cm).put(9L, wrapper);

        Thread closer = new Thread(() -> cm.closeConnection(9L));
        closer.start();
        assertTrue(closeEntered.await(2, TimeUnit.SECONDS), "物理 close 应已进入");

        // close 仍在阻塞期间，其他需要 this 监视器的连接操作必须能立即进入
        AtomicBoolean gotMonitor = new AtomicBoolean(false);
        Thread other = new Thread(() -> {
            synchronized (cm) {
                gotMonitor.set(true);
            }
        });
        other.start();
        other.join(2000);

        assertTrue(gotMonitor.get(),
                "物理 close（可能卡 TCP 超时）期间不能持有 this 监视器阻塞其他连接的建连/关闭");
        releaseClose.countDown();
        closer.join(2000);
    }
}
// @AI-End f8Wm3 20260929 Claude Code
