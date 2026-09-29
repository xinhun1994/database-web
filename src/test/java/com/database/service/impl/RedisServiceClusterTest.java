package com.database.service.impl;

import com.database.dto.ConnectionDTO;
import com.database.dto.RedisDeleteRequest;
import com.database.dto.RedisDeserializeRequest;
import com.database.dto.RedisFlushRequest;
import com.database.dto.RedisHashFieldDeleteRequest;
import com.database.dto.RedisHashFieldUpdateRequest;
import com.database.dto.RedisKeyDTO;
import com.database.dto.RedisKeyListRequest;
import com.database.dto.RedisKeyListResponse;
import com.database.dto.RedisValueDTO;
import com.database.dto.RedisValueRequest;
import com.database.dto.RedisValueUpdateRequest;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.util.ConnectionManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisCluster;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.ScanParams;
import redis.clients.jedis.ScanResult;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// @AI-Begin Rc9T4 20260921 Claude Code
/**
 * RedisServiceImpl 集群模式兼容性单测。
 * 背景：集群连接（dynamicParams.redisClusterMode=true）调用各接口时，
 * 旧实现直接走 ConnectionManager.getJedis() 抛"集群模式不支持单机Jedis操作"，
 * 或走 JedisCluster.scan 触发 hash-tag 限制。本测试用 mock 的
 * 两 master + 一 replica 拓扑验证：
 * 1) 单 key 命令直接经 JedisCluster 自动路由；
 * 2) SCAN/DBSIZE/FLUSHALL 逐 master 节点执行并汇总，replica 必须被过滤；
 * 3) 多 key 删除逐 key 执行，避免 CROSSSLOT。
 * 无需 Spring 容器与真实 Redis。
 */
class RedisServiceClusterTest {

    private ConnectionManager connectionManager;
    private RedisServiceImpl service;
    private JedisCluster cluster;
    private Jedis master1;
    private Jedis master2;
    private Jedis replica;

    @BeforeEach
    void setUp() {
        ConnectionConfigRepository repository = mock(ConnectionConfigRepository.class);
        connectionManager = mock(ConnectionManager.class);
        service = new RedisServiceImpl(repository, connectionManager);
        cluster = mock(JedisCluster.class);
        master1 = mock(Jedis.class);
        master2 = mock(Jedis.class);
        replica = mock(Jedis.class);

        ConnectionConfig config = new ConnectionConfig();
        config.setId(5L);
        config.setDatabaseType("redis");
        config.setHost("cluster");
        config.setPort(0);
        config.setDynamicParams("{\"redisClusterMode\":\"true\",\"redisClusterNodes\":\"10.0.0.1:7000,10.0.0.2:7001,10.0.0.3:7002\"}");
        when(repository.findById(5L)).thenReturn(Optional.of(config));

        when(connectionManager.getJedisCluster(any(ConnectionDTO.class))).thenReturn(cluster);

        // 集群拓扑：两个 master + 一个 replica（replica 数据与 master 重复，统计/扫描必须跳过）
        JedisPool pool1 = mock(JedisPool.class);
        JedisPool pool2 = mock(JedisPool.class);
        JedisPool pool3 = mock(JedisPool.class);
        when(pool1.getResource()).thenReturn(master1);
        when(pool2.getResource()).thenReturn(master2);
        when(pool3.getResource()).thenReturn(replica);
        Map<String, JedisPool> nodes = new LinkedHashMap<>();
        nodes.put("10.0.0.1:7000", pool1);
        nodes.put("10.0.0.2:7001", pool2);
        nodes.put("10.0.0.3:7002", pool3);
        when(cluster.getClusterNodes()).thenReturn(nodes);

        when(master1.info("replication")).thenReturn("# Replication\r\nrole:master\r\nconnected_slaves:1\r\n");
        when(master2.info("replication")).thenReturn("# Replication\r\nrole:master\r\nconnected_slaves:1\r\n");
        when(replica.info("replication")).thenReturn("# Replication\r\nrole:slave\r\nmaster_host:10.0.0.1\r\n");
    }

    @Test
    void getDatabaseKeyCount_cluster_sumsMasterNodesOnly() {
        when(master1.dbSize()).thenReturn(100L);
        when(master2.dbSize()).thenReturn(200L);
        when(replica.dbSize()).thenReturn(300L);

        Long count = service.getDatabaseKeyCount(5L, 0);

        assertEquals(300L, count, "集群 key 总数应为各 master dbSize 之和，replica 不计入");
        verify(replica, never()).dbSize();
    }

    @Test
    void getKeyList_cluster_scansAllMasterNodes() {
        when(master1.scan(eq("0"), any(ScanParams.class)))
                .thenReturn(new ScanResult<>("0", Arrays.asList("b:2", "a:1")));
        when(master2.scan(eq("0"), any(ScanParams.class)))
                .thenReturn(new ScanResult<>("0", List.of("c:3")));
        when(cluster.exists(anyString())).thenReturn(true);
        when(cluster.ttl(anyString())).thenReturn(-1L);
        when(cluster.type("a:1")).thenReturn("string");
        when(cluster.type("b:2")).thenReturn("list");
        when(cluster.type("c:3")).thenReturn("set");
        when(cluster.get("a:1")).thenReturn("v1");
        when(cluster.llen("b:2")).thenReturn(3L);
        when(cluster.scard("c:3")).thenReturn(2L);

        RedisKeyListRequest request = new RedisKeyListRequest();
        request.setConnectionId(5L);
        request.setDatabase(0);
        request.setPage(1);
        request.setSize(10);
        RedisKeyListResponse response = service.getKeyList(request);

        assertEquals(3L, response.getTotal(), "两个 master 的 key 应聚合");
        List<String> keys = new ArrayList<>();
        for (RedisKeyDTO k : response.getKeys()) {
            keys.add(k.getKey());
        }
        assertEquals(Arrays.asList("a:1", "b:2", "c:3"), keys, "key 应按字典序返回");
        // 集群下禁止走 JedisCluster.scan（hash-tag 限制），也不允许扫 replica
        verify(cluster, never()).scan(anyString(), any(ScanParams.class));
        verify(replica, never()).scan(anyString(), any(ScanParams.class));
    }

    @Test
    void getValue_cluster_usesClusterCommands() {
        when(cluster.exists("k")).thenReturn(true);
        when(cluster.type("k")).thenReturn("string");
        when(cluster.ttl("k")).thenReturn(100L);
        when(cluster.get("k")).thenReturn("hello");

        RedisValueRequest request = new RedisValueRequest();
        request.setConnectionId(5L);
        request.setDatabase(0);
        request.setKey("k");
        RedisValueDTO dto = service.getValue(request);

        assertEquals("hello", dto.getValue());
        assertEquals(5L, dto.getSize());
        assertEquals(100L, dto.getTtl());
    }

    @Test
    void updateValue_cluster_stringWithTtl() {
        RedisValueUpdateRequest request = new RedisValueUpdateRequest();
        request.setConnectionId(5L);
        request.setDatabase(0);
        request.setKey("k");
        request.setType("string");
        request.setValue("v");
        request.setTtl(5L);

        service.updateValue(request);

        verify(cluster).set("k", "v");
        verify(cluster).expire("k", 5L);
    }

    @Test
    void updateValue_cluster_listRewrites() {
        RedisValueUpdateRequest request = new RedisValueUpdateRequest();
        request.setConnectionId(5L);
        request.setDatabase(0);
        request.setKey("k");
        request.setType("list");
        request.setValue(Arrays.asList("a", "b"));

        service.updateValue(request);

        verify(cluster).del("k");
        verify(cluster).rpush("k", "a", "b");
    }

    @Test
    void deleteKeys_cluster_deletesOneByOne() {
        RedisDeleteRequest request = new RedisDeleteRequest();
        request.setConnectionId(5L);
        request.setDatabase(0);
        request.setKeys(Arrays.asList("k1", "k2"));

        service.deleteKeys(request);

        // 必须逐 key 删除：多 key 一次 del 跨 slot 会被客户端拒绝（CROSSSLOT）
        verify(cluster).del("k1");
        verify(cluster).del("k2");
        verify(cluster, never()).del(any(String[].class));
    }

    @Test
    void flushDatabase_cluster_flushAllMastersOnly() {
        RedisFlushRequest request = new RedisFlushRequest();
        request.setConnectionId(5L);
        request.setDatabase(0);

        service.flushDatabase(request);

        verify(master1).flushAll();
        verify(master2).flushAll();
        verify(replica, never()).flushAll();
    }

    @Test
    void flushDatabase_cluster_rejectsNonZeroDatabase() {
        RedisFlushRequest request = new RedisFlushRequest();
        request.setConnectionId(5L);
        request.setDatabase(5);

        // 集群只有 db0，按指定 db 清空的语义不成立，必须明确拒绝而非静默清空全集群
        assertThrows(RuntimeException.class, () -> service.flushDatabase(request));
        verify(master1, never()).flushAll();
    }

    @Test
    void hashField_cluster_updateAndDelete() {
        RedisHashFieldUpdateRequest updateRequest = new RedisHashFieldUpdateRequest();
        updateRequest.setConnectionId(5L);
        updateRequest.setDatabase(0);
        updateRequest.setKey("k");
        updateRequest.setField("f");
        updateRequest.setValue("v");
        service.updateHashField(updateRequest);
        verify(cluster).hset("k", "f", "v");

        RedisHashFieldDeleteRequest deleteRequest = new RedisHashFieldDeleteRequest();
        deleteRequest.setConnectionId(5L);
        deleteRequest.setDatabase(0);
        deleteRequest.setKey("k");
        deleteRequest.setField("f");
        service.deleteHashField(deleteRequest);
        verify(cluster).hdel("k", "f");
    }

    @Test
    void deserializeValue_cluster_readsBytesWithUtf8Key() {
        String key = "测试键";
        when(cluster.exists(key)).thenReturn(true);
        when(cluster.type(key)).thenReturn("string");
        when(cluster.get(any(byte[].class))).thenReturn("plain".getBytes(StandardCharsets.UTF_8));

        RedisDeserializeRequest request = new RedisDeserializeRequest();
        request.setConnectionId(5L);
        request.setDatabase(0);
        request.setKey(key);
        request.setFormat("javaserialize");
        Object result = service.deserializeValue(request);

        // 非 Java 序列化数据会返回带 _error 的 Map，证明读取链路已走通
        assertTrue(result instanceof Map && ((Map<?, ?>) result).containsKey("_error"));
        // key 必须按 UTF-8 编码为字节，不能用平台默认 charset（中文 Windows 为 GBK 会转坏）
        verify(cluster).get(argThat((byte[] b) -> Arrays.equals(b, key.getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    void getDatabaseKeyCount_standalone_stillUsesSingleJedis() {
        ConnectionConfigRepository repository = mock(ConnectionConfigRepository.class);
        ConnectionManager cm = mock(ConnectionManager.class);
        RedisServiceImpl standaloneService = new RedisServiceImpl(repository, cm);
        ConnectionConfig config = new ConnectionConfig();
        config.setId(6L);
        config.setDatabaseType("redis");
        config.setHost("127.0.0.1");
        config.setPort(6379);
        when(repository.findById(6L)).thenReturn(Optional.of(config));
        Jedis jedis = mock(Jedis.class);
        when(cm.getJedis(any(ConnectionDTO.class), eq(3))).thenReturn(jedis);
        when(jedis.dbSize()).thenReturn(42L);

        Long count = standaloneService.getDatabaseKeyCount(6L, 3);

        assertEquals(42L, count, "单机模式仍走 Jedis.dbSize，行为不回归");
    }
}
// @AI-End Rc9T4 20260921 Claude Code
