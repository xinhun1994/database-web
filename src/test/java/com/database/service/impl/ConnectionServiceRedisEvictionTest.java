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
import org.mockito.InOrder;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// @AI-Begin P9wM3 20260929 Claude Code
/**
 * ConnectionServiceImpl 对 Redis 资源驱逐的接线单测。
 * 验证：编辑 Redis 连接时驱逐“旧端点”的池/集群；删除 Redis 连接时先驱逐再删库记录；
 * 非 Redis 连接不触发 Redis 驱逐。无需 Spring 容器。
 */
class ConnectionServiceRedisEvictionTest {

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
        // @AI-Begin n6Xq4 20260929 Claude Code
        // mock 按 host/port/password 产出稳定端点键，以模拟“同端点相等、改端点不等”
        when(connectionManager.redisEndpointKey(any(ConnectionDTO.class))).thenAnswer(invocation -> {
            ConnectionDTO d = invocation.getArgument(0);
            return "ep:" + d.getHost() + ":" + d.getPort() + ":"
                    + (d.getPassword() != null ? d.getPassword() : "");
        });
        // @AI-End n6Xq4 20260929 Claude Code
    }

    private ConnectionConfig redisConfig(Long id, String host) {
        ConnectionConfig config = new ConnectionConfig();
        config.setId(id);
        config.setDatabaseType("redis");
        config.setHost(host);
        config.setPort(6379);
        return config;
    }

    private ConnectionDTO redisDto(String host) {
        ConnectionDTO dto = new ConnectionDTO();
        dto.setDatabaseType("redis");
        dto.setHost(host);
        dto.setPort(6379);
        return dto;
    }

    @Test
    void update_redis_evictsOldEndpoint() {
        ConnectionConfig old = redisConfig(9L, "oldhost");
        when(repository.findById(9L)).thenReturn(Optional.of(old));
        when(repository.save(any(ConnectionConfig.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        service.update(9L, redisDto("newhost"));

        // 必须驱逐的是旧端点（覆盖写前的配置），而不是新端点
        verify(connectionManager).evictRedis(argThat(dto -> "oldhost".equals(dto.getHost())));
    }

    @Test
    void delete_redis_evictsBeforeDeletingRecord() {
        when(repository.findById(9L)).thenReturn(Optional.of(redisConfig(9L, "redis-host")));

        service.delete(9L);

        // @AI-Begin f3Wm8 20260929 Claude Code
        // 用 InOrder 锁定“先驱逐、再删库、后关闭”，独立 verify 无法保证相对次序
        InOrder order = inOrder(connectionManager, repository, kafkaConnectionManager);
        order.verify(connectionManager).evictRedis(any(ConnectionDTO.class));
        order.verify(repository).deleteById(9L);
        order.verify(connectionManager).closeConnection(9L);
        order.verify(kafkaConnectionManager).evict(9L);
        // @AI-End f3Wm8 20260929 Claude Code
    }

    @Test
    void delete_nonRedis_doesNotEvictRedis() {
        ConnectionConfig oracle = new ConnectionConfig();
        oracle.setId(10L);
        oracle.setDatabaseType("oracle");
        oracle.setHost("ora-host");
        when(repository.findById(10L)).thenReturn(Optional.of(oracle));

        service.delete(10L);

        verify(connectionManager, never()).evictRedis(any(ConnectionDTO.class));
        verify(connectionManager).closeConnection(10L);
        verify(repository).deleteById(10L);
    }

    // @AI-Begin h9Kp2 20260929 Claude Code
    @Test
    void update_sameEndpoint_doesNotEvict() {
        ConnectionConfig old = redisConfig(9L, "host");
        when(repository.findById(9L)).thenReturn(Optional.of(old));
        when(repository.save(any(ConnectionConfig.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // 仅改名称等非端点字段，host/port/password 完全不变
        ConnectionDTO incoming = redisDto("host");
        incoming.setName("新名称");
        service.update(9L, incoming);

        verify(connectionManager, never()).evictRedis(any(ConnectionDTO.class));
    }
    // @AI-End h9Kp2 20260929 Claude Code

    // @AI-Begin g5Nv7 20260929 Claude Code
    @Test
    void update_changedPassword_evictsOldEndpoint() {
        ConnectionConfig old = redisConfig(9L, "host");
        when(repository.findById(9L)).thenReturn(Optional.of(old));
        when(repository.save(any(ConnectionConfig.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // 轮换密码属于端点变化，必须驱逐旧池
        ConnectionDTO incoming = redisDto("host");
        incoming.setPassword("newpw");
        service.update(9L, incoming);

        verify(connectionManager).evictRedis(any(ConnectionDTO.class));
    }
    // @AI-End g5Nv7 20260929 Claude Code

    // @AI-Begin x4Lp8 20260929 Claude Code
    @Test
    void update_redisChangedToOtherType_sameEndpoint_evicts() {
        // 关键：改类型但 host/port/password 完全相同，端点键相等，只有“类型变更”分支能触发驱逐
        ConnectionConfig old = new ConnectionConfig();
        old.setId(9L);
        old.setDatabaseType("redis");
        old.setHost("h");
        old.setPort(6379);
        old.setPassword("x");
        when(repository.findById(9L)).thenReturn(Optional.of(old));
        when(repository.save(any(ConnectionConfig.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ConnectionDTO incoming = new ConnectionDTO();
        incoming.setDatabaseType("mysql");
        incoming.setHost("h");
        incoming.setPort(6379);
        incoming.setPassword("x");
        incoming.setDatabase("db");
        incoming.setUsername("u");
        incoming.setName("改类型");

        service.update(9L, incoming);

        verify(connectionManager).evictRedis(argThat(dto -> "h".equals(dto.getHost())));
    }
    // @AI-End x4Lp8 20260929 Claude Code
}
// @AI-End P9wM3 20260929 Claude Code
