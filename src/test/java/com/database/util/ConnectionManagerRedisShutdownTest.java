package com.database.util;

import com.database.dto.ConnectionDTO;
import org.junit.jupiter.api.Test;
import redis.clients.jedis.JedisCluster;
import redis.clients.jedis.JedisPool;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

// @AI-Begin x7Qw3 20260929 Claude Code
/**
 * ConnectionManager @PreDestroy 停机清理单测。
 * 背景：shutdownConnectionCleanup 在关闭 JDBC 连接后还需关闭全部 Redis 池与集群，
 * 否则应用重启/重新部署时遗留 TCP 连接与 JedisCluster 内部节点池。本测试验证：
 * 调用停机清理后，缓存的池/集群都被 close 且两个缓存被清空。
 * connectionCache 为空时无 sleep 开销，cleanupExecutor 空闲 awaitTermination 立即返回。
 */
class ConnectionManagerRedisShutdownTest {

    private ConnectionDTO clusterDto(String nodes) {
        ConnectionDTO dto = new ConnectionDTO();
        dto.setDatabaseType("redis");
        dto.setHost("cluster");
        dto.setPort(0);
        dto.setPassword("p");
        Map<String, String> params = new HashMap<>();
        params.put("redisClusterMode", "true");
        params.put("redisClusterNodes", nodes);
        dto.setDynamicParams(params);
        return dto;
    }

    @SuppressWarnings("unchecked")
    private Map<String, JedisPool> poolCache(ConnectionManager cm) throws Exception {
        Field field = ConnectionManager.class.getDeclaredField("redisPoolCache");
        field.setAccessible(true);
        return (Map<String, JedisPool>) field.get(cm);
    }

    @SuppressWarnings("unchecked")
    private Map<String, JedisCluster> clusterCache(ConnectionManager cm) throws Exception {
        Field field = ConnectionManager.class.getDeclaredField("redisClusterCache");
        field.setAccessible(true);
        return (Map<String, JedisCluster>) field.get(cm);
    }

    @Test
    void shutdown_closesAllRedisResourcesAndClearsCaches() throws Exception {
        ConnectionManager cm = new ConnectionManager();
        JedisPool pool = mock(JedisPool.class);
        JedisCluster cluster = mock(JedisCluster.class);
        ConnectionDTO standalone = new ConnectionDTO();
        standalone.setDatabaseType("redis");
        standalone.setHost("10.9.9.9");
        standalone.setPort(6379);
        standalone.setPassword("p");
        poolCache(cm).put(cm.redisEndpointKey(standalone), pool);
        clusterCache(cm).put(cm.redisEndpointKey(clusterDto("10.0.0.1:7000,10.0.0.2:7001")),
                cluster);

        cm.shutdownConnectionCleanup();

        verify(pool).close();
        verify(cluster).close();
        assertTrue(poolCache(cm).isEmpty(), "停机后单机池缓存必须清空");
        assertTrue(clusterCache(cm).isEmpty(), "停机后集群缓存必须清空");
    }
}
// @AI-End x7Qw3 20260929 Claude Code
