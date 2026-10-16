package com.database.service.impl;

import com.database.dto.ConnectionDTO;
import com.database.kafka.KafkaConnectionManager;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.repository.SystemUserRepository;
import com.database.repository.UserConnectionGrantRepository;
import com.database.service.AuthorizationService;
import com.database.util.ConnectionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// @AI-Begin r5Nq2 20260929 Claude Code
/**
 * Redis 集群节点配置边界校验单测。
 * 背景：dynamicParams 内容不经过 bean 校验，可存入 "1.1.1.1:abc"、端口越界、节点串为空
 * 等畸形集群配置；这些毒记录在键计算抛 NumberFormatException 后无法删除、无法编辑。
 * 本测试验证：保存阶段即拒绝非法集群节点串；合法串正常保存；
 * 对加入校验前已落库的毒记录，删除仍能走到 deleteById（键计算已改为全函数）。
 */
class ConnectionServiceRedisValidationTest {

    private ConnectionConfigRepository repository;
    private ConnectionManager connectionManager;
    private KafkaConnectionManager kafkaConnectionManager;
    private ConnectionServiceImpl service;

    @BeforeEach
    void setUp() {
        repository = mock(ConnectionConfigRepository.class);
        connectionManager = mock(ConnectionManager.class);
        kafkaConnectionManager = mock(KafkaConnectionManager.class);
        AuthorizationService authorizationService = mock(AuthorizationService.class);
        SystemUserRepository userRepository = mock(SystemUserRepository.class);
        UserConnectionGrantRepository grantRepository = mock(UserConnectionGrantRepository.class);
        service = new ConnectionServiceImpl(repository, connectionManager, kafkaConnectionManager,
                authorizationService, userRepository, grantRepository);
    }

    private ConnectionDTO clusterDto(String nodes) {
        ConnectionDTO dto = new ConnectionDTO();
        dto.setName("集群连接");
        dto.setDatabaseType("redis");
        dto.setHost("cluster");
        dto.setPort(0);
        Map<String, String> params = new HashMap<>();
        params.put("redisClusterMode", "true");
        params.put("redisClusterNodes", nodes);
        dto.setDynamicParams(params);
        return dto;
    }

    @Test
    void save_cluster_nonNumericPort_isRejected() {
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> service.save(clusterDto("1.1.1.1:abc,2.2.2.2:7000")),
                "非数字端口必须在保存阶段拒绝");
        assertTrue(ex.getMessage().contains("节点"), "异常文案应指向集群节点配置问题");
        verify(repository, never()).save(any());
    }

    @Test
    void save_cluster_portOutOfRange_isRejected() {
        assertThrows(RuntimeException.class,
                () -> service.save(clusterDto("1.1.1.1:70000")),
                "超出 1-65535 的端口必须在保存阶段拒绝");
        verify(repository, never()).save(any());
    }

    @Test
    void save_cluster_emptyNodes_isRejected() {
        assertThrows(RuntimeException.class,
                () -> service.save(clusterDto("")),
                "集群节点串为空必须在保存阶段拒绝");
        verify(repository, never()).save(any());
    }

    @Test
    void save_cluster_validNodes_isAccepted() {
        when(repository.save(any(ConnectionConfig.class))).thenAnswer(inv -> {
            ConnectionConfig c = inv.getArgument(0);
            c.setId(1L);
            return c;
        });

        assertDoesNotThrow(() -> service.save(clusterDto("1.1.1.1:7000, 2.2.2.2:7001")));
        verify(repository).save(any(ConnectionConfig.class));
    }

    @Test
    void delete_poisonClusterNodes_stillDeletesRecord() {
        // 使用真实 ConnectionManager：毒记录键计算若抛异常，deleteById 永远不会执行
        ConnectionManager realManager = new ConnectionManager();
        AuthorizationService authorizationService = mock(AuthorizationService.class);
        SystemUserRepository userRepository = mock(SystemUserRepository.class);
        UserConnectionGrantRepository grantRepository = mock(UserConnectionGrantRepository.class);
        ConnectionServiceImpl serviceWithRealManager = new ConnectionServiceImpl(
                repository, realManager, kafkaConnectionManager,
                authorizationService, userRepository, grantRepository);

        ConnectionConfig poison = new ConnectionConfig();
        poison.setId(9L);
        poison.setDatabaseType("redis");
        poison.setHost("cluster");
        poison.setPort(0);
        poison.setDynamicParams("{\"redisClusterMode\":\"true\",\"redisClusterNodes\":\"h:abc\"}");
        when(repository.findById(9L)).thenReturn(Optional.of(poison));

        assertDoesNotThrow(() -> serviceWithRealManager.delete(9L),
                "删除毒记录不能因 Redis 键计算失败而被封死");
        verify(repository).deleteById(9L);
    }
}
// @AI-End r5Nq2 20260929 Claude Code
