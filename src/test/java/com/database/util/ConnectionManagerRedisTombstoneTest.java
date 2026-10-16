package com.database.util;

import com.database.dto.ConnectionDTO;
import org.junit.jupiter.api.Test;
import redis.clients.jedis.JedisCluster;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.exceptions.JedisConnectionException;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

// @AI-Begin q4Xn8 20260929 Claude Code
/**
 * Redis 驱逐“墓碑”拒绝短期重建单测。
 * 背景：删除/改端点时先 evict 再写内部库，而在途请求可能已读到配置、随后才取池，
 * 旧实现会让它 computeIfAbsent 用“已删除的旧端点”重建出新池；该键再无任何驱逐路径，
 * 池与空闲 TCP 连接成为孤儿直到进程重启。
 * 本测试验证：驱逐后短期内同键取池/取集群必须快速失败（提示稍后重试），绝不重建，
 * 也不在缓存中留下任何条目。
 */
class ConnectionManagerRedisTombstoneTest {

    private ConnectionDTO standaloneDto(String host, int port) {
        ConnectionDTO dto = new ConnectionDTO();
        dto.setDatabaseType("redis");
        dto.setHost(host);
        dto.setPort(port);
        return dto;
    }

    private ConnectionDTO clusterDto(String nodes) {
        ConnectionDTO dto = new ConnectionDTO();
        dto.setDatabaseType("redis");
        dto.setHost("cluster");
        dto.setPort(0);
        Map<String, String> params = new HashMap<>();
        params.put("redisClusterMode", "true");
        params.put("redisClusterNodes", nodes);
        dto.setDynamicParams(params);
        return dto;
    }

    @SuppressWarnings("unchecked")
    private Map<String, JedisPool> standaloneCache(ConnectionManager cm) throws Exception {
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
    void evictRedis_standalone_thenGetJedis_refusesRebuild() throws Exception {
        ConnectionManager cm = new ConnectionManager();
        JedisPool pool = mock(JedisPool.class);
        ConnectionDTO dto = standaloneDto("127.0.0.1", 16379);
        standaloneCache(cm).put(cm.redisEndpointKey(dto), pool);

        cm.evictRedis(dto);

        JedisConnectionException ex = assertThrows(JedisConnectionException.class,
                () -> cm.getJedis(dto, 0),
                "刚被驱逐（删除/改端点）的旧配置不能立即重建连接池");
        assertTrue(ex.getMessage().contains("稍后重试"),
                "必须是墓碑拒绝语义，不能是真实连不上 Redis 的异常：" + ex.getMessage());
        assertTrue(standaloneCache(cm).isEmpty(), "墓碑窗口内缓存不得出现重建出的池");
        verify(pool).close();
    }

    @Test
    void evictRedis_cluster_thenGetJedisCluster_refusesRebuild() throws Exception {
        ConnectionManager cm = new ConnectionManager();
        JedisCluster cluster = mock(JedisCluster.class);
        ConnectionDTO dto = clusterDto("h1:7000,h2:7001");
        clusterCache(cm).put(cm.redisEndpointKey(dto), cluster);

        cm.evictRedis(dto);

        JedisConnectionException ex = assertThrows(JedisConnectionException.class,
                () -> cm.getJedisCluster(dto),
                "刚被驱逐（删除/改端点）的旧集群配置不能立即重建集群连接");
        assertTrue(ex.getMessage().contains("稍后重试"),
                "必须是墓碑拒绝语义，不能是真实连不上种子节点的异常：" + ex.getMessage());
        assertTrue(clusterCache(cm).isEmpty(), "墓碑窗口内缓存不得出现重建出的集群");
        verify(cluster).close();
    }
}
// @AI-End q4Xn8 20260929 Claude Code
