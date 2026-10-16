package com.database.util;

import com.database.dto.ConnectionDTO;
import org.junit.jupiter.api.Test;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.exceptions.JedisConnectionException;
import redis.clients.jedis.exceptions.JedisDataException;

import java.lang.reflect.Field;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// @AI-Begin L8xQ2 20260929 Claude Code
/**
 * ConnectionManager.getJedis 连接归还单测。
 * 单机 Redis 在 pool.getResource() 之后执行 jedis.select(index)，若服务端 DB 数不足
 * （如 redis-server --databases 8 而请求 db8）会抛 JedisDataException。此时借出的 Jedis
 * 必须立即归还，否则该资源永久泄漏，反复选中连接会耗尽连接池（maxTotal=20）。
 * 通过反射预置连接池，无需 Spring 容器与真实 Redis。
 */
class ConnectionManagerRedisLeakTest {

    private static final String HOST = "10.9.9.9";
    private static final int PORT = 6379;
    private static final String PASSWORD = "secret";

    private ConnectionDTO dto() {
        ConnectionDTO dto = new ConnectionDTO();
        dto.setDatabaseType("redis");
        dto.setHost(HOST);
        dto.setPort(PORT);
        dto.setPassword(PASSWORD);
        return dto;
    }

    @SuppressWarnings("unchecked")
    private void seedPool(ConnectionManager cm, JedisPool pool) throws Exception {
        Field field = ConnectionManager.class.getDeclaredField("redisPoolCache");
        field.setAccessible(true);
        Map<String, JedisPool> cache = (Map<String, JedisPool>) field.get(cm);
        // @AI-Begin r8Vm3 20260929 Claude Code
        cache.put(ConnectionManager.standalonePoolKey(HOST, PORT, PASSWORD), pool);
        // @AI-End r8Vm3 20260929 Claude Code
    }

    @Test
    void selectFailure_returnsBorrowedJedisToPool() throws Exception {
        ConnectionManager cm = new ConnectionManager();
        JedisPool pool = mock(JedisPool.class);
        Jedis jedis = mock(Jedis.class);
        when(pool.getResource()).thenReturn(jedis);
        // 服务端只有 db0-7，select(8) 越界
        doThrow(new JedisDataException("ERR DB index is out of range")).when(jedis).select(8);
        seedPool(cm, pool);

        assertThrows(JedisDataException.class, () -> cm.getJedis(dto(), 8),
                "select 越界异常必须原样向上抛出");
        // 关键断言：异常路径仍归还借出的连接，防止资源泄漏
        verify(jedis).close();
    }

    @Test
    void selectSuccess_returnsJedisWithoutClosing() throws Exception {
        ConnectionManager cm = new ConnectionManager();
        JedisPool pool = mock(JedisPool.class);
        Jedis jedis = mock(Jedis.class);
        when(pool.getResource()).thenReturn(jedis);
        seedPool(cm, pool);

        Jedis result = cm.getJedis(dto(), 2);

        assertSame(jedis, result, "应返回借出的 Jedis");
        verify(jedis).select(2);
        // 成功路径由调用方负责归还，getJedis 不能提前 close
        verify(jedis, never()).close();
    }

    // @AI-Begin t5Nq9 20260929 Claude Code
    @Test
    void selectFailureWithFailingClose_stillThrowsOriginalSelectException() throws Exception {
        ConnectionManager cm = new ConnectionManager();
        JedisPool pool = mock(JedisPool.class);
        Jedis jedis = mock(Jedis.class);
        when(pool.getResource()).thenReturn(jedis);
        // select 越界，且连接已半断导致归还动作自身也失败
        doThrow(new JedisDataException("ERR DB index is out of range")).when(jedis).select(8);
        doThrow(new JedisConnectionException("Could not return the resource")).when(jedis).close();
        seedPool(cm, pool);

        // 必须保真原始 select 异常，不能用 close 异常掩盖，否则上层排障方向全错
        assertThrows(JedisDataException.class, () -> cm.getJedis(dto(), 8));
        verify(jedis).close();
    }
    // @AI-End t5Nq9 20260929 Claude Code
}
// @AI-End L8xQ2 20260929 Claude Code
