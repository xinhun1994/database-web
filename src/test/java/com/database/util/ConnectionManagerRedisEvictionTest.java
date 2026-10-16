package com.database.util;

import com.database.dto.ConnectionDTO;
import org.junit.jupiter.api.Test;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisCluster;
import redis.clients.jedis.JedisPool;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// @AI-Begin R4nK7 20260929 Claude Code
/**
 * ConnectionManager Redis 资源驱逐与缓存键单测。
 * 覆盖：连接被编辑/删除时驱逐单机池与集群连接（close + 移除）；以及把缓存键从 32 位
 * String.hashCode() 改为完整配置字符串后，仅密码不同但 hashCode 恰好碰撞的两条配置
 * 不再串用同一个连接池。通过反射注入缓存，无需 Spring 容器与真实 Redis。
 */
class ConnectionManagerRedisEvictionTest {

    private ConnectionDTO standaloneDto(String host, int port, String password) {
        ConnectionDTO dto = new ConnectionDTO();
        dto.setDatabaseType("redis");
        dto.setHost(host);
        dto.setPort(port);
        dto.setPassword(password);
        return dto;
    }

    private ConnectionDTO clusterDto(String nodes, String password) {
        ConnectionDTO dto = new ConnectionDTO();
        dto.setDatabaseType("redis");
        dto.setHost("cluster");
        dto.setPort(0);
        dto.setPassword(password);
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
    void evictRedis_standalone_closesAndRemovesPool() throws Exception {
        ConnectionManager cm = new ConnectionManager();
        JedisPool pool = mock(JedisPool.class);
        // @AI-Begin q3Xn8 20260929 Claude Code
        // 预期键直接取生产编码器的结果，避免测试与实现各写一份字面量“自洽但都错”
        ConnectionDTO dto = standaloneDto("10.9.9.9", 6379, "p");
        String key = cm.redisEndpointKey(dto);
        standaloneCache(cm).put(key, pool);

        cm.evictRedis(dto);
        // @AI-End q3Xn8 20260929 Claude Code

        verify(pool).close();
        assertFalse(standaloneCache(cm).containsKey(key), "驱逐后连接池条目必须移除");
    }

    @Test
    void evictRedis_cluster_closesAndRemovesCluster() throws Exception {
        ConnectionManager cm = new ConnectionManager();
        JedisCluster cluster = mock(JedisCluster.class);
        String nodes = "10.0.0.1:7000,10.0.0.2:7001";
        // @AI-Begin b8Kp6 20260929 Claude Code
        ConnectionDTO dto = clusterDto(nodes, "p");
        String key = cm.redisEndpointKey(dto);
        clusterCache(cm).put(key, cluster);

        cm.evictRedis(dto);
        // @AI-End b8Kp6 20260929 Claude Code

        verify(cluster).close();
        assertFalse(clusterCache(cm).containsKey(key), "驱逐后集群条目必须移除");
    }

    @Test
    void poolsWithCollidingHashCodes_areNotAliased() throws Exception {
        ConnectionManager cm = new ConnectionManager();
        // @AI-Begin h2Wm9 20260929 Claude Code
        // 键统一由生产编码器生成；旧 32 位 hashCode 实现下 Aa/BB 会串用同一个池
        String keyA = ConnectionManager.standalonePoolKey("127.0.0.1", 6379, "Aa");
        String keyB = ConnectionManager.standalonePoolKey("127.0.0.1", 6379, "BB");
        assertFalse(keyA.equals(keyB), "不同密码的键必须不同");
        // @AI-Begin s8Lq4 20260929 Claude Code
        // 直接钉住长度前缀结构：一旦退化成朴素 host|port|password 拼接，这两条字面量断言立即变红
        assertEquals("9:127.0.0.1|6379|2:Aa", keyA);
        assertEquals("9:127.0.0.1|6379|2:BB", keyB);
        // @AI-End s8Lq4 20260929 Claude Code
        // @AI-End h2Wm9 20260929 Claude Code

        JedisPool poolA = mock(JedisPool.class);
        JedisPool poolB = mock(JedisPool.class);
        Jedis jedisA = mock(Jedis.class);
        Jedis jedisB = mock(Jedis.class);
        when(poolA.getResource()).thenReturn(jedisA);
        when(poolB.getResource()).thenReturn(jedisB);
        Map<String, JedisPool> cache = standaloneCache(cm);
        cache.put(keyA, poolA);
        cache.put(keyB, poolB);

        assertSame(jedisA, cm.getJedis(standaloneDto("127.0.0.1", 6379, "Aa"), 0),
                "配置 A 必须命中自己的连接池");
        assertSame(jedisB, cm.getJedis(standaloneDto("127.0.0.1", 6379, "BB"), 0),
                "配置 B 必须命中自己的连接池，不能因 hashCode 碰撞串用 A 的池");
    }

    // @AI-Begin w7Kp2 20260929 Claude Code
    @Test
    void keysWithDelimiterInjection_areNotAliased() throws Exception {
        ConnectionManager cm = new ConnectionManager();
        // 朴素 host|port|password 拼接下这两组恰好得到同一字符串（host 吸收分隔符）
        String keyA = ConnectionManager.standalonePoolKey("1", 2, "3|X|Y");
        String keyB = ConnectionManager.standalonePoolKey("1|2", 3, "X|Y");
        assertFalse(keyA.equals(keyB), "长度前缀编码后分隔符注入不应再碰撞");

        JedisPool poolA = mock(JedisPool.class);
        JedisPool poolB = mock(JedisPool.class);
        Jedis jedisA = mock(Jedis.class);
        Jedis jedisB = mock(Jedis.class);
        when(poolA.getResource()).thenReturn(jedisA);
        when(poolB.getResource()).thenReturn(jedisB);
        Map<String, JedisPool> cache = standaloneCache(cm);
        cache.put(keyA, poolA);
        cache.put(keyB, poolB);

        assertSame(jedisA, cm.getJedis(standaloneDto("1", 2, "3|X|Y"), 0),
                "配置 A 必须命中自己的池");
        assertSame(jedisB, cm.getJedis(standaloneDto("1|2", 3, "X|Y"), 0),
                "含分隔符主机不能串用另一配置的池");
    }
    // @AI-End w7Kp2 20260929 Claude Code

    // @AI-Begin n3Xq9 20260929 Claude Code
    @Test
    void clusterKeys_normalizeNodeOrderSpacingAndTrailingComma() {
        // 同一物理集群的三种文本写法：节点重排、逗号后空格、结尾多余逗号
        String base = ConnectionManager.clusterCacheKey("h1:7000,h2:7001", "p");
        String reordered = ConnectionManager.clusterCacheKey("h2:7001, h1:7000", "p");
        String trailingComma = ConnectionManager.clusterCacheKey("h1:7000,h2:7001,", "p");
        assertEquals(base, reordered, "节点顺序不同但物理集群相同，缓存键必须相等");
        assertEquals(base, trailingComma, "结尾逗号不影响节点集合，缓存键必须相等");

        assertNotEquals(base, ConnectionManager.clusterCacheKey("h1:7000,h3:7002", "p"),
                "节点集合不同，缓存键必须不同");
        assertNotEquals(base, ConnectionManager.clusterCacheKey("h1:7000,h2:7001", "q"),
                "密码不同，缓存键必须不同");
    }
    // @AI-End n3Xq9 20260929 Claude Code

    // @AI-Begin m7Lq3 20260929 Claude Code
    @Test
    void clusterKeys_malformedPortSegment_doesNotThrow_andDropsBadSegment() {
        // 畸形节点串可能已在加入校验前落库；删除/编辑都必须计算缓存键，
        // 键计算一旦抛 NumberFormatException，记录将无法删除、无法编辑
        assertEquals(ConnectionManager.clusterCacheKey("h1:7000", "p"),
                ConnectionManager.clusterCacheKey("h1:7000,bad:abc", "p"),
                "非数字端口段应被忽略而不是抛异常");
        assertEquals(ConnectionManager.clusterCacheKey("h1:7000", "p"),
                ConnectionManager.clusterCacheKey("h1:7000,bad:99999999999", "p"),
                "超出 int 范围的端口段应被忽略而不是抛异常");
        assertEquals(ConnectionManager.clusterCacheKey("", "p"),
                ConnectionManager.clusterCacheKey("bad:abc", "p"),
                "全部段均非法时归一为空串，仍然不能抛异常");
    }
    // @AI-End m7Lq3 20260929 Claude Code

    // @AI-Begin v9Wn4 20260929 Claude Code
    @Test
    void clusterKeys_hostCaseFolds_toSamePhysicalCluster() {
        // DNS 主机名大小写不敏感：大小写变体是同一物理集群，必须同键，
        // 否则重复建 JedisCluster（连接数翻倍），且大小写-only 编辑会误驱逐
        assertEquals(ConnectionManager.clusterCacheKey("RedisA:7000,RedisB:7001", "p"),
                ConnectionManager.clusterCacheKey("redisa:7000,redisb:7001", "p"),
                "主机名大小写变体必须归一为同一缓存键");
    }
    // @AI-End v9Wn4 20260929 Claude Code
}
// @AI-End R4nK7 20260929 Claude Code
