package com.database.util;

import com.database.dto.ConnectionDTO;
import org.junit.jupiter.api.Test;
import redis.clients.jedis.exceptions.JedisConnectionException;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// @AI-Begin q7Wn4 20260929 Claude Code
/**
 * ConnectionManager 集群空拓扑拒绝入缓存单测。
 * 背景：JedisCluster 在所有种子节点不可达、节点串无法解析（无 host:port）时仍会构造成功，
 * 只是 getClusterNodes() 为空；旧实现把这种“空壳毒实例”长期缓存，且节点恢复后永不自愈。
 * 本测试验证：取不到任何节点时直接抛出，且绝不写入缓存，下次调用可重新引导。
 * 空节点集合下构造器不发起任何网络连接，测试无需真实 Redis。
 */
class ConnectionManagerClusterEmptyTopologyTest {

    private ConnectionDTO clusterDtoWithNodes(String nodes) {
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
    private Map<String, ?> clusterCache(ConnectionManager cm) throws Exception {
        Field field = ConnectionManager.class.getDeclaredField("redisClusterCache");
        field.setAccessible(true);
        return (Map<String, ?>) field.get(cm);
    }

    @Test
    void getJedisCluster_unparseableNodes_throwsAndNotCached() throws Exception {
        ConnectionManager cm = new ConnectionManager();

        // "badnode" 无冒号，parseClusterNodes 解析为空集，构造出空壳集群
        assertThrows(JedisConnectionException.class,
                () -> cm.getJedisCluster(clusterDtoWithNodes("badnode")),
                "解析不出任何节点时必须失败闭合");
        assertTrue(clusterCache(cm).isEmpty(), "空拓扑毒实例绝不能写入缓存");
    }

    @Test
    void getJedisCluster_emptyNodes_throwsAndNotCached() throws Exception {
        ConnectionManager cm = new ConnectionManager();

        assertThrows(JedisConnectionException.class,
                () -> cm.getJedisCluster(clusterDtoWithNodes("")),
                "节点串为空时必须失败闭合");
        assertTrue(clusterCache(cm).isEmpty(), "空拓扑毒实例绝不能写入缓存");
    }
}
// @AI-End q7Wn4 20260929 Claude Code
