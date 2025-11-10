package com.database.util;

import com.database.dto.ConnectionDTO;
import com.database.dto.ConnectionTestResult;
import com.database.enums.DatabaseType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
@Slf4j
public class ConnectionManager {
    
    private final Map<Long, Connection> connectionCache = new ConcurrentHashMap<>();
    private final Map<Long, JedisPool> redisPoolCache = new ConcurrentHashMap<>();
    
    public Connection getConnection(ConnectionDTO dto, DatabaseType dbType) throws SQLException {
        String url = buildJdbcUrl(dto, dbType);
        Connection conn = DriverManager.getConnection(url, dto.getUsername(), dto.getPassword());
        conn.setAutoCommit(dto.getAutoCommit() != null ? dto.getAutoCommit() : true);
        return conn;
    }
    
    public Connection getConnection(Long connectionId, ConnectionDTO dto, DatabaseType dbType) throws SQLException {
        Connection conn = connectionCache.get(connectionId);
        if (conn == null || conn.isClosed()) {
            conn = getConnection(dto, dbType);
            connectionCache.put(connectionId, conn);
        }
        return conn;
    }
    
    public void closeConnection(Long connectionId) {
        Connection conn = connectionCache.remove(connectionId);
        if (conn != null) {
            try {
                conn.close();
            } catch (SQLException e) {
                log.error("关闭连接失败", e);
            }
        }
    }
    
    public Jedis getJedis(ConnectionDTO dto) {
        return getJedis(dto, 0);
    }
    
    public Jedis getJedis(ConnectionDTO dto, int databaseIndex) {
        String key = dto.getHost() + ":" + dto.getPort();
        JedisPool pool = redisPoolCache.computeIfAbsent((long) key.hashCode(), k -> {
            JedisPoolConfig config = new JedisPoolConfig();
            config.setMaxTotal(10);
            config.setMaxIdle(5);
            config.setMinIdle(1);
            config.setTestOnBorrow(true);
            config.setTestOnReturn(false);
            config.setTestWhileIdle(true);
            config.setTestOnCreate(true);
            config.setMaxWait(Duration.ofMillis(3000));
            return new JedisPool(config, dto.getHost(), dto.getPort(), 3000);
        });
        Jedis jedis = pool.getResource();
        // 切换到指定的数据库
        if (databaseIndex >= 0 && databaseIndex <= 15) {
            jedis.select(databaseIndex);
        }
        return jedis;
    }
    
    public ConnectionTestResult testRedisConnection(ConnectionDTO dto) {
        Jedis jedis = null;
        try {
            jedis = getJedis(dto);
            String result = jedis.ping();
            if ("PONG".equals(result)) {
                return ConnectionTestResult.success();
            } else {
                return ConnectionTestResult.error("Redis连接测试失败: 未收到预期的响应");
            }
        } catch (redis.clients.jedis.exceptions.JedisConnectionException e) {
            log.error("Redis连接测试失败", e);
            String errorMessage = extractRedisErrorMessage(e);
            return ConnectionTestResult.error(errorMessage);
        } catch (Exception e) {
            log.error("Redis连接测试失败", e);
            String errorMessage = e.getMessage();
            if (errorMessage == null || errorMessage.trim().isEmpty()) {
                errorMessage = "Redis连接失败: " + e.getClass().getSimpleName();
            }
            return ConnectionTestResult.error(errorMessage);
        } finally {
            if (jedis != null) {
                try {
                    jedis.close();
                } catch (Exception e) {
                    log.warn("关闭Jedis连接失败", e);
                }
            }
        }
    }
    
    public ConnectionTestResult testJdbcConnection(ConnectionDTO dto, DatabaseType dbType) {
        Connection conn = null;
        try {
            conn = getConnection(dto, dbType);
            if (conn == null || conn.isClosed()) {
                return ConnectionTestResult.error("无法建立数据库连接");
            }
            // 执行简单查询验证连接是否真正可用
            String testSql = getTestSql(dbType);
            try (java.sql.Statement stmt = conn.createStatement();
                 java.sql.ResultSet rs = stmt.executeQuery(testSql)) {
                if (rs.next()) {
                    return ConnectionTestResult.success();
                } else {
                    return ConnectionTestResult.error("连接测试查询未返回结果");
                }
            }
        } catch (SQLException e) {
            log.error("JDBC连接测试失败", e);
            String errorMessage = extractErrorMessage(e);
            return ConnectionTestResult.error(errorMessage);
        } catch (Exception e) {
            log.error("JDBC连接测试失败", e);
            String errorMessage = e.getMessage();
            if (errorMessage == null || errorMessage.trim().isEmpty()) {
                errorMessage = "连接测试失败: " + e.getClass().getSimpleName();
            }
            return ConnectionTestResult.error(errorMessage);
        } finally {
            if (conn != null) {
                try {
                    conn.close();
                } catch (SQLException e) {
                    log.error("关闭测试连接失败", e);
                }
            }
        }
    }
    
    private String extractErrorMessage(SQLException e) {
        String message = e.getMessage();
        Throwable cause = e.getCause();
        
        // 检查底层异常
        if (cause != null) {
            String causeMessage = cause.getMessage();
            if (causeMessage != null) {
                // Oracle特定的网络错误
                if (causeMessage.contains("Got minus one from a read call")) {
                    return "网络连接错误: 无法连接到数据库服务器，请检查主机地址、端口和网络连接。可能原因：防火墙阻止、服务器不可达或网络延迟";
                }
                if (causeMessage.contains("Connection refused") || causeMessage.contains("connect lapse")) {
                    return "连接被拒绝: 无法连接到数据库服务器，请检查主机地址和端口";
                }
            }
        }
        
        if (message != null && !message.trim().isEmpty()) {
            // 提取关键错误信息
            // 优先检查 Oracle 特定的 IO 错误
            if (message.contains("IO 错误") && message.contains("Got minus one from a read call")) {
                // 检查是否有 connect lapse 信息，这通常表示连接建立失败
                if (message.contains("connect lapse")) {
                    return "网络连接错误: 无法连接到Oracle数据库服务器。可能原因：\n" +
                           "1. 主机地址或端口不正确\n" +
                           "2. 数据库服务未启动\n" +
                           "3. 防火墙阻止连接\n" +
                           "4. 网络延迟或超时\n" +
                           "5. SID或服务名配置错误\n" +
                           "请检查连接参数和网络连接";
                }
                return "网络连接错误: 无法连接到数据库服务器，请检查主机地址、端口和网络连接";
            } else if (message.contains("Got minus one from a read call")) {
                return "网络连接错误: 无法连接到数据库服务器，请检查主机地址、端口和网络连接";
            } else if (message.contains("ORA-")) {
                // Oracle 错误码
                return "Oracle数据库错误: " + message;
            } else if (message.contains("Access denied") || message.contains("authentication")) {
                return "认证失败: 用户名或密码错误";
            } else if (message.contains("Unknown database") || message.contains("does not exist")) {
                return "数据库不存在: " + message;
            } else if (message.contains("Connection refused") || message.contains("connect lapse")) {
                return "连接被拒绝: 请检查数据库服务是否运行";
            } else if (message.contains("timeout") || message.contains("timed out")) {
                return "连接超时: 无法在指定时间内连接到数据库服务器";
            }
            return message;
        }
        return "数据库连接失败: " + e.getClass().getSimpleName();
    }
    
    private String extractRedisErrorMessage(redis.clients.jedis.exceptions.JedisConnectionException e) {
        String message = e.getMessage();
        Throwable cause = e.getCause();
        
        if (cause != null) {
            if (cause instanceof java.net.SocketTimeoutException) {
                return "连接超时: 无法在指定时间内连接到Redis服务器，请检查主机地址、端口和网络连接";
            }
            if (cause instanceof java.net.ConnectException) {
                return "连接被拒绝: 无法连接到Redis服务器，请检查主机地址和端口";
            }
            String causeMessage = cause.getMessage();
            if (causeMessage != null && causeMessage.contains("timed out")) {
                return "连接超时: 无法在指定时间内连接到Redis服务器";
            }
            if (causeMessage != null && causeMessage.contains("Unexpected end of stream")) {
                return "连接中断: Redis服务器意外关闭了连接，请检查服务器状态";
            }
        }
        
        if (message != null && !message.trim().isEmpty()) {
            if (message.contains("timeout") || message.contains("timed out")) {
                return "连接超时: 无法在指定时间内连接到Redis服务器";
            }
            if (message.contains("Unexpected end of stream")) {
                return "连接中断: Redis服务器意外关闭了连接";
            }
            if (message.contains("Connection refused")) {
                return "连接被拒绝: 无法连接到Redis服务器，请检查主机地址和端口";
            }
            return message;
        }
        return "Redis连接失败: " + e.getClass().getSimpleName();
    }
    
    private String getTestSql(DatabaseType dbType) {
        switch (dbType) {
            case ORACLE:
                return "SELECT 1 FROM DUAL";
            case MYSQL:
                return "SELECT 1";
            case DM:
                return "SELECT 1";
            default:
                return "SELECT 1";
        }
    }
    
    private String buildJdbcUrl(ConnectionDTO dto, DatabaseType dbType) {
        switch (dbType) {
            case ORACLE:
                // Oracle 支持两种连接格式：
                // 1. SID 格式：jdbc:oracle:thin:@host:port:sid
                // 2. 服务名格式：jdbc:oracle:thin:@//host:port/service_name
                // 如果 database 字段包含斜杠或点，使用服务名格式；否则使用 SID 格式
                String database = dto.getDatabase();
                if (database != null && (database.contains("/") || database.contains("."))) {
                    // 使用服务名格式
                    return String.format("jdbc:oracle:thin:@//%s:%d/%s", 
                        dto.getHost(), dto.getPort(), database);
                } else {
                    // 使用 SID 格式
                    return String.format("jdbc:oracle:thin:@%s:%d:%s", 
                        dto.getHost(), dto.getPort(), database);
                }
            case MYSQL:
                return String.format("jdbc:mysql://%s:%d/%s?useSSL=false&serverTimezone=UTC&characterEncoding=utf8", 
                    dto.getHost(), dto.getPort(), dto.getDatabase());
            case DM:
                return String.format("jdbc:dm://%s:%d?schema=%s", 
                    dto.getHost(), dto.getPort(), dto.getDatabase());
            default:
                throw new IllegalArgumentException("Unsupported database type: " + dbType);
        }
    }
}

