package com.database.service.impl;

import com.database.dto.ConnectionDTO;
import com.database.kafka.KafkaConnectionManager;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.repository.SystemUserRepository;
import com.database.repository.UserConnectionGrantRepository;
import com.database.service.AuthorizationService;
import com.database.util.ConnectionManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.Connection;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// @AI-Begin w3Xq8 20260929 Claude Code
/**
 * delete 事务回滚后墓碑必须撤销的回归单测。
 * 背景：closeConnection 在事务提交前执行并登记删除墓碑；
 * 若随后提交失败导致回滚，配置行恢复，墓碑若不撤销会把存活配置永久封死。
 * 测试手工初始化 TransactionSynchronization 环境（无需 Spring 容器与真实事务），
 * 取出 delete 注册的回调，模拟回滚/提交两种结局验证墓碑语义。
 */
class ConnectionServiceDeleteRollbackTest {

    private final ConnectionConfigRepository repository = mock(ConnectionConfigRepository.class);
    private final ConnectionManager connectionManager = new ConnectionManager();
    private final KafkaConnectionManager kafkaManager = mock(KafkaConnectionManager.class);
    private final AuthorizationService authService = mock(AuthorizationService.class);
    private final SystemUserRepository userRepository = mock(SystemUserRepository.class);
    private final UserConnectionGrantRepository grantRepository = mock(UserConnectionGrantRepository.class);

    private final ConnectionServiceImpl service = new ConnectionServiceImpl(
            repository, connectionManager, kafkaManager, authService,
            userRepository, grantRepository);

    private ConnectionConfig mysqlConfig() {
        ConnectionConfig config = new ConnectionConfig();
        config.setId(7L);
        config.setName("x");
        config.setDatabaseType("mysql");
        config.setHost("10.0.0.1");
        config.setPort(3306);
        config.setDatabase("db");
        config.setUsername("u");
        config.setPassword("p");
        return config;
    }

    private boolean tombstonePresent(long id) {
        try {
            java.lang.reflect.Field field =
                    ConnectionManager.class.getDeclaredField("jdbcDeleteTombstones");
            field.setAccessible(true);
            com.github.benmanes.caffeine.cache.Cache<Long, Boolean> cache =
                    (com.github.benmanes.caffeine.cache.Cache<Long, Boolean>) field.get(connectionManager);
            return cache.getIfPresent(id) != null;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @AfterEach
    void clearTx() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clear();
        }
    }

    @Test
    void delete_whenTransactionRolledBack_clearsTombstone() throws Exception {
        Connection physical = mock(Connection.class);
        when(physical.isClosed()).thenReturn(false);
        java.lang.reflect.Constructor<?> ctor =
                Class.forName("com.database.util.ConnectionManager$ConnectionWrapper")
                        .getDeclaredConstructor(Connection.class);
        ctor.setAccessible(true);
        Object wrapper = ctor.newInstance(physical);
        java.lang.reflect.Field cacheField =
                ConnectionManager.class.getDeclaredField("connectionCache");
        cacheField.setAccessible(true);
        @SuppressWarnings("unchecked")
        java.util.Map<Long, Object> cache =
                (java.util.Map<Long, Object>) cacheField.get(connectionManager);
        cache.put(7L, wrapper);

        when(repository.findById(7L)).thenReturn(Optional.of(mysqlConfig()));

        // 手工建立同步注册环境，等价于处于 @Transactional 事务中
        TransactionSynchronizationManager.initSynchronization();
        service.delete(7L);

        List<TransactionSynchronization> synchronizations =
                TransactionSynchronizationManager.getSynchronizations();
        assertEquals(1, synchronizations.size(), "delete 必须注册事务完成回调");
        assertTrue(tombstonePresent(7L), "删除执行期间必须有墓碑阻止窗口内重建");

        // 事务最终回滚：配置行恢复，墓碑必须立即撤销（物理连接已关，下次取连接惰性重建）
        synchronizations.get(0).afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
        assertFalse(tombstonePresent(7L), "回滚后存活配置不能继续带删除墓碑");
    }

    @Test
    void delete_whenTransactionCommitted_keepsTombstone() {
        when(repository.findById(7L)).thenReturn(Optional.of(mysqlConfig()));
        TransactionSynchronizationManager.initSynchronization();

        service.delete(7L);

        List<TransactionSynchronization> synchronizations =
                TransactionSynchronizationManager.getSynchronizations();
        synchronizations.get(0).afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
        assertTrue(tombstonePresent(7L), "提交成功后墓碑仍应保留至 TTL，拦截迟到的在途请求");
    }
}
// @AI-End w3Xq8 20260929 Claude Code
