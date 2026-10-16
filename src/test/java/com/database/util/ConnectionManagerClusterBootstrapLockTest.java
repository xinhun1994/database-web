package com.database.util;

import com.database.dto.ConnectionDTO;
import org.junit.jupiter.api.Test;

import java.net.ServerSocket;
import java.net.Socket;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertTrue;

// @AI-Begin w2Kp9 20260929 Claude Code
/**
 * 集群引导期间驱逐不被阻塞单测。
 * 背景：旧实现在 ConcurrentHashMap.computeIfAbsent 的映射函数内 new JedisCluster，
 * 构造器同步发起 TCP 建连与 CLUSTER SLOTS，种子节点静默丢包时可阻塞数秒至数十秒；
 * 期间 evictRedis 对同键的 remove 因 bin 锁被映射函数持有而全程阻塞，而该 remove
 * 位于 @Transactional 的 delete/update 内，数据库事务与 HTTP 线程被长时间占住。
 * 本测试用“接受连接但永不回复”的本地 ServerSocket 模拟引导阻塞，验证引导进行中
 * evictRedis 必须毫秒级返回；引导线程最终因空拓扑失败且缓存为空。
 */
class ConnectionManagerClusterBootstrapLockTest {

    @Test
    void evictDuringBootstrap_returnsImmediately_andBootstrapNotCached() throws Exception {
        ConnectionManager cm = new ConnectionManager();

        // 只 listen/backlog，不 accept 不回复：TCP 可连上，但 CLUSTER SLOTS 读超时（3 秒）
        try (ServerSocket server = new ServerSocket(0)) {
            int port = server.getLocalPort();

            ConnectionDTO dto = new ConnectionDTO();
            dto.setDatabaseType("redis");
            dto.setHost("cluster");
            dto.setPort(0);
            Map<String, String> params = new HashMap<>();
            params.put("redisClusterMode", "true");
            params.put("redisClusterNodes", "127.0.0.1:" + port);
            dto.setDynamicParams(params);

            AtomicReference<Throwable> bootstrapError = new AtomicReference<>();
            Thread bootstrapThread = new Thread(() -> {
                try {
                    cm.getJedisCluster(dto);
                } catch (Throwable t) {
                    bootstrapError.set(t);
                }
            }, "cluster-bootstrap-test");
            bootstrapThread.start();

            // 等待引导线程进入“已连上、等 CLUSTER SLOTS 回复”阶段
            Thread.sleep(500);

            long start = System.nanoTime();
            cm.evictRedis(dto);
            long elapsedMs = (System.nanoTime() - start) / 1_000_000;

            // 旧 computeIfAbsent 实现会阻塞到引导结束（约还剩 2.5 秒以上）；新实现应近乎立即返回
            assertTrue(elapsedMs < 1500,
                    "引导期间驱逐不能被 bin 锁阻塞，实际耗时 " + elapsedMs + "ms");

            bootstrapThread.join(20000);
            assertTrue(!bootstrapThread.isAlive(), "引导线程必须在超时窗口内结束");
            Throwable err = bootstrapError.get();
            assertTrue(err instanceof redis.clients.jedis.exceptions.JedisConnectionException,
                    "无 CLUSTER SLOTS 回复时引导必须失败闭合，实际：" + err);

            java.lang.reflect.Field field =
                    ConnectionManager.class.getDeclaredField("redisClusterCache");
            field.setAccessible(true);
            Map<?, ?> cache = (Map<?, ?>) field.get(cm);
            assertTrue(cache.isEmpty(), "引导失败（且已驱逐）时缓存必须保持为空");

            // 防止句柄泄漏：主动消费掉 backlog 中的连接
            try {
                server.setSoTimeout(500);
                Socket socket = server.accept();
                socket.close();
            } catch (Exception ignored) {
            }
        }
    }
}
// @AI-End w2Kp9 20260929 Claude Code
