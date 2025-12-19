package com.database.util;

import com.database.dto.ConnectionDTO;
import com.database.dto.ConnectionTestResult;
import com.database.enums.DatabaseType;
import com.database.service.SystemSettingsService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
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
    
    @Autowired(required = false)
    private SystemSettingsService systemSettingsService;
    
    // 默认超时时间（毫秒）
    private static final Long DEFAULT_CONNECTION_TIMEOUT = 60000L; // 60秒
    
    public Connection getConnection(ConnectionDTO dto, DatabaseType dbType) throws SQLException {
        // VPN环境下增加重试次数，提高连接成功率
        return getConnectionWithRetry(dto, dbType, 5); // 默认重试5次（VPN环境下）
    }
    
    /**
     * 带重试机制的数据库连接方法
     * 针对VPN环境下的网络不稳定问题，增加重试机制
     */
    private Connection getConnectionWithRetry(ConnectionDTO dto, DatabaseType dbType, int maxRetries) throws SQLException {
        String url = buildJdbcUrl(dto, dbType);
        SQLException lastException = null;

        // 兜底：在某些环境下 JDBC Driver 不会被 SPI 自动加载，显式加载一次
        tryLoadJdbcDriver(dbType);
        
        for (int attempt = 1; attempt <= maxRetries; attempt++) {
            // 为Oracle连接添加超时配置
            // 注意：Oracle JDBC URL参数需要通过Properties设置，不能直接添加到URL中
            java.util.Properties props = new java.util.Properties();
            props.setProperty("user", dto.getUsername());
            props.setProperty("password", dto.getPassword());
            
            if (dbType == DatabaseType.ORACLE) {
                // 获取配置的连接超时时间
                Long connectionTimeout = getConnectionTimeout();
                
                // Oracle连接属性
                // oracle.net.CONNECT_TIMEOUT: 连接超时（毫秒），默认是0（无限等待）
                // VPN环境下网络延迟较大，增加连接超时时间
                // 如果配置的超时时间小于120秒，在VPN环境下使用120秒作为最小超时时间
                long actualTimeout = Math.max(connectionTimeout, 120000L); // 至少120秒
                props.setProperty("oracle.net.CONNECT_TIMEOUT", String.valueOf(actualTimeout));
                
                // oracle.jdbc.ReadTimeout: 读取超时（毫秒），增加超时时间以支持长时间执行的SQL
                props.setProperty("oracle.jdbc.ReadTimeout", "600000"); // 10分钟读取超时
                
                // oracle.net.READ_TIMEOUT: 网络读取超时（毫秒）
                props.setProperty("oracle.net.READ_TIMEOUT", "600000"); // 10分钟网络读取超时
                
                // 针对VPN环境的优化：启用TCP keepalive
                props.setProperty("oracle.net.keepAlive", "true"); // 启用TCP keepalive
                
                // VPN代理环境下的额外优化参数
                // oracle.net.TCP_NODELAY: 禁用Nagle算法，减少延迟
                props.setProperty("oracle.net.TCP_NODELAY", "true");
                
                // oracle.jdbc.TcpNoDelay: 同上，JDBC层面的TCP_NODELAY
                props.setProperty("oracle.jdbc.TcpNoDelay", "true");
                
                // oracle.net.recvBufferSize: 接收缓冲区大小（字节），增加缓冲区以应对网络延迟
                props.setProperty("oracle.net.recvBufferSize", "32768"); // 32KB
                
                // oracle.net.sendBufferSize: 发送缓冲区大小（字节）
                props.setProperty("oracle.net.sendBufferSize", "32768"); // 32KB
                
                // oracle.net.retryCount: 网络重试次数，VPN环境下增加重试
                props.setProperty("oracle.net.retryCount", "3");
                
                // oracle.net.retryDelay: 重试延迟（毫秒）
                props.setProperty("oracle.net.retryDelay", "1000");
                
                log.debug("Oracle连接配置（VPN优化）: CONNECT_TIMEOUT={}ms, keepAlive=true, TCP_NODELAY=true", actualTimeout);
            }
            
            try {
                Connection conn = DriverManager.getConnection(url, props);
                conn.setAutoCommit(dto.getAutoCommit() != null ? dto.getAutoCommit() : true);
                if (attempt > 1) {
                    log.info("数据库连接成功（第{}次尝试）: host={}, port={}, database={}", 
                        attempt, dto.getHost(), dto.getPort(), dto.getDatabase());
                }
                return conn;
            } catch (SQLException e) {
                lastException = e;
                String errorMsg = e.getMessage();
                boolean shouldRetry = false;
                
                // 判断是否应该重试：网络相关错误在VPN环境下可以重试
                if (errorMsg != null) {
                    if (errorMsg.contains("IO 错误") || 
                        errorMsg.contains("Got minus one from a read call") ||
                        errorMsg.contains("connect lapse") ||
                        errorMsg.contains("timeout") ||
                        errorMsg.contains("timed out") ||
                        errorMsg.contains("Connection refused") ||
                        errorMsg.contains("Network is unreachable") ||
                        errorMsg.contains("No route to host") ||
                        errorMsg.contains("Connection reset")) {
                        shouldRetry = true;
                    }
                }
                
                if (shouldRetry && attempt < maxRetries) {
                    // VPN环境下使用更长的等待时间，给网络更多恢复时间
                    long waitTime = attempt * 2000; // 递增等待时间：2秒、4秒、6秒、8秒、10秒...
                    log.warn("数据库连接失败（第{}次尝试），{}ms后重试: host={}, port={}, database={}, error={}", 
                        attempt, waitTime, dto.getHost(), dto.getPort(), dto.getDatabase(), errorMsg);
                    try {
                        Thread.sleep(waitTime);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new SQLException("连接重试被中断", ie);
                    }
                } else {
                    // 最后一次尝试失败或不应该重试的错误
                    if (attempt >= maxRetries) {
                        log.error("数据库连接失败（已重试{}次）: host={}, port={}, database={}, databaseType={}, error={}", 
                            maxRetries, dto.getHost(), dto.getPort(), dto.getDatabase(), dbType, errorMsg);
                    } else {
                        log.error("数据库连接失败（不可重试的错误）: host={}, port={}, database={}, databaseType={}, error={}", 
                            dto.getHost(), dto.getPort(), dto.getDatabase(), dbType, errorMsg);
                    }
                    break;
                }
            }
        }
        
        // 所有重试都失败，抛出最后一次异常
        if (lastException != null) {
            throw lastException;
        } else {
            // 理论上不应该到达这里，但为了安全起见
            throw new SQLException("数据库连接失败: 未知错误");
        }
    }
    
    public Connection getConnection(Long connectionId, ConnectionDTO dto, DatabaseType dbType) throws SQLException {
        Connection conn = connectionCache.get(connectionId);
        if (conn == null || conn.isClosed()) {
            try {
                conn = getConnection(dto, dbType);
                // 验证连接是否真正可用
                if (conn != null && !conn.isClosed()) {
                    try (java.sql.Statement stmt = conn.createStatement()) {
                        stmt.executeQuery(getTestSql(dbType)).close();
                    }
                }
                connectionCache.put(connectionId, conn);
            } catch (SQLException e) {
                // 如果连接失败，从缓存中移除
                connectionCache.remove(connectionId);
                throw e;
            }
        } else {
            // 验证缓存的连接是否仍然有效
            try {
                if (conn.isClosed() || !conn.isValid(2)) { // 2秒验证超时
                    log.warn("缓存的连接已失效，重新创建连接: connectionId={}", connectionId);
                    connectionCache.remove(connectionId);
                    conn = getConnection(dto, dbType);
                    connectionCache.put(connectionId, conn);
                }
            } catch (SQLException e) {
                log.warn("验证连接失败，重新创建连接: connectionId={}", connectionId, e);
                connectionCache.remove(connectionId);
                conn = getConnection(dto, dbType);
                connectionCache.put(connectionId, conn);
            }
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
                           "4. 网络延迟或超时（VPN代理环境下常见）\n" +
                           "5. SID或服务名配置错误\n" +
                           "6. VPN代理配置问题或网络不稳定\n" +
                           "建议：\n" +
                           "- 检查VPN连接是否正常\n" +
                           "- 尝试增加连接超时时间\n" +
                           "- 检查数据库服务器是否可达\n" +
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
            case GAUSSDB:
                return "SELECT 1";
            default:
                return "SELECT 1";
        }
    }
    
    /**
     * 获取连接超时时间（毫秒）
     * 优先使用系统配置，如果没有配置则使用默认值
     */
    private Long getConnectionTimeout() {
        if (systemSettingsService != null) {
            try {
                // 对于连接操作，使用SQL执行连接超时时间
                return systemSettingsService.getSqlExecutionConnectionTimeout();
            } catch (Exception e) {
                log.warn("获取系统配置超时时间失败，使用默认值", e);
            }
        }
        return DEFAULT_CONNECTION_TIMEOUT;
    }
    
    /**
     * 获取查询连接超时时间（毫秒）
     * 用于SQL查询操作
     */
    public Long getQueryConnectionTimeout() {
        if (systemSettingsService != null) {
            try {
                return systemSettingsService.getSqlQueryConnectionTimeout();
            } catch (Exception e) {
                log.warn("获取系统配置查询超时时间失败，使用默认值", e);
            }
        }
        return DEFAULT_CONNECTION_TIMEOUT;
    }
    
    private String buildJdbcUrl(ConnectionDTO dto, DatabaseType dbType) {
        switch (dbType) {
            case ORACLE:
                // Oracle 支持两种连接格式：
                // 1. SID 格式：jdbc:oracle:thin:@host:port:sid
                // 2. 服务名格式：jdbc:oracle:thin:@//host:port/service_name
                // 如果 database 字段包含斜杠或点，使用服务名格式；否则使用 SID 格式
                String database = dto.getDatabase();
                if (database == null || database.trim().isEmpty()) {
                    throw new IllegalArgumentException("Oracle数据库连接需要指定SID或服务名");
                }
                if (database.contains("/") || database.contains(".")) {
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
            case GAUSSDB:
                // GaussDB 支持多主机格式（HA/读写分离等场景）：
                // jdbc:gaussdb://host1:port1,host2:port2/database?currentSchema=schema
                // 约定：前端 host 字段允许直接填 host:port,host:port；若某段不含端口则补 dto.port
                String rawHosts = dto.getHost();
                if (rawHosts == null || rawHosts.trim().isEmpty()) {
                    throw new IllegalArgumentException("GaussDB数据库连接需要指定主机地址");
                }
                if (dto.getDatabase() == null || dto.getDatabase().trim().isEmpty()) {
                    throw new IllegalArgumentException("GaussDB数据库连接需要指定数据库名");
                }

                String hosts = normalizeHostsWithOptionalPort(rawHosts, dto.getPort());
                StringBuilder gaussUrl = new StringBuilder();
                gaussUrl.append("jdbc:gaussdb://")
                        .append(hosts)
                        .append("/")
                        .append(dto.getDatabase().trim());
                if (dto.getSchema() != null && !dto.getSchema().trim().isEmpty()) {
                    String encodedSchema = URLEncoder.encode(dto.getSchema().trim(), StandardCharsets.UTF_8);
                    gaussUrl.append("?currentSchema=").append(encodedSchema);
                }
                return gaussUrl.toString();
            default:
                throw new IllegalArgumentException("Unsupported database type: " + dbType);
        }
    }

    private String normalizeHostsWithOptionalPort(String rawHosts, Integer defaultPort) {
        String[] parts = rawHosts.split(",");
        java.util.List<String> normalized = new java.util.ArrayList<>();
        for (String part : parts) {
            if (part == null) continue;
            String hostPart = part.trim();
            if (hostPart.isEmpty()) continue;
            // 如果用户已填 host:port，则直接使用；否则补默认端口（保持现有 DTO 结构兼容）
            int lastColon = hostPart.lastIndexOf(':');
            boolean hasNumericPort = false;
            if (lastColon > 0 && lastColon < hostPart.length() - 1) {
                String maybePort = hostPart.substring(lastColon + 1);
                if (!maybePort.isEmpty() && maybePort.chars().allMatch(Character::isDigit)) {
                    hasNumericPort = true;
                }
            }
            if (hasNumericPort) {
                normalized.add(hostPart);
            } else {
                if (defaultPort == null) {
                    throw new IllegalArgumentException("端口不能为空");
                }
                normalized.add(hostPart + ":" + defaultPort);
            }
        }
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("GaussDB数据库连接需要指定有效的主机地址");
        }
        return String.join(",", normalized);
    }

    private void tryLoadJdbcDriver(DatabaseType dbType) {
        if (dbType == null) return;
        try {
            if (dbType == DatabaseType.GAUSSDB) {
                // 常见 Driver 类名（不同版本可能不同，做多候选兜底）
                try {
                    Class.forName("com.huawei.gaussdb.jdbc.Driver");
                    return;
                } catch (ClassNotFoundException ignored) { }
                try {
                    Class.forName("com.huawei.gaussdb.Driver");
                    return;
                } catch (ClassNotFoundException ignored) { }
            }
            if (dbType.getDriverClass() != null) {
                Class.forName(dbType.getDriverClass());
            }
        } catch (Throwable t) {
            // 仅兜底，不影响后续 DriverManager 的正常报错与提示
            log.debug("显式加载JDBC驱动失败（忽略，继续由DriverManager处理）: dbType={}, err={}", dbType, t.getMessage());
        }
    }
}

