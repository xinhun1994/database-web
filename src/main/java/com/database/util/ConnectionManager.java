package com.database.util;

import com.database.dto.ConnectionDTO;
import com.database.dto.ConnectionTestResult;
import com.database.enums.DatabaseType;
import com.database.kafka.KafkaClientPropertiesFactory;
import com.database.service.SystemSettingsService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisCluster;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;
import redis.clients.jedis.HostAndPort;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.Properties;
import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;

import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.DescribeClusterOptions;

@Component
@Slf4j
public class ConnectionManager {
    
    /**
     * 连接包装类，用于跟踪连接的使用状态
     */
    private static class ConnectionWrapper {
        private final Connection connection;
        private final AtomicLong lastAccessTime = new AtomicLong(System.currentTimeMillis());
        private volatile boolean markedForRemoval = false;
        
        ConnectionWrapper(Connection connection) {
            this.connection = connection;
        }
        
        Connection getConnection() {
            lastAccessTime.set(System.currentTimeMillis());
            markedForRemoval = false;
            return connection;
        }
        
        long getIdleTime() {
            return System.currentTimeMillis() - lastAccessTime.get();
        }
        
        boolean isMarkedForRemoval() {
            return markedForRemoval;
        }

        void markForRemoval() {
            this.markedForRemoval = true;
        }
        // @AI-Begin Cw4Yp 20260804 Claude
        // 上次 SQL 执行失败后事务可能处于 aborted 状态（如 PostgreSQL 25P02），
        // 复用前需 rollback 清理，避免污染后续查询
        private volatile boolean dirtyAfterError = false;

        void markDirtyAfterError() {
            this.dirtyAfterError = true;
        }

        boolean isDirtyAfterError() {
            return this.dirtyAfterError;
        }

        void clearDirtyAfterError() {
            this.dirtyAfterError = false;
        }
        // @AI-End Cw4Yp 20260804 Claude
    }
    
    private final Map<Long, ConnectionWrapper> connectionCache = new ConcurrentHashMap<>();
    private final Map<Long, JedisPool> redisPoolCache = new ConcurrentHashMap<>();
    private final Map<Long, JedisCluster> redisClusterCache = new ConcurrentHashMap<>();
    private final ScheduledExecutorService cleanupExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "ConnectionCleanup");
        t.setDaemon(true);
        return t;
    });
    
    @Autowired(required = false)
    private SystemSettingsService systemSettingsService;
    
    // 默认超时时间（毫秒）
    private static final Long DEFAULT_CONNECTION_TIMEOUT = 60000L; // 60秒
    
    // 连接清理间隔（分钟）
    private static final int CONNECTION_CLEANUP_INTERVAL = 5;
    
    // 连接最大空闲时间（毫秒），超过此时间的空闲连接才会被清理
    private static final long MAX_IDLE_TIME_MS = 30 * 60 * 1000; // 30分钟
    
    public Connection getConnection(ConnectionDTO dto, DatabaseType dbType) throws SQLException {
        return getConnectionWithRetry(dto, dbType, 5); // 默认重试5次
    }
    
    /**
     * 带重试机制的数据库连接方法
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
                props.setProperty("oracle.net.CONNECT_TIMEOUT", String.valueOf(connectionTimeout));
                
                // oracle.jdbc.ReadTimeout: 读取超时（毫秒），增加超时时间以支持长时间执行的SQL
                // 注意：这个超时是Statement级别的，需要配合Statement.setQueryTimeout使用
                Long queryTimeout = getQueryConnectionTimeout();
                // 约定：queryTimeout == 0 表示“永不超时”，驱动层 read timeout 也应为 0（无限等待）
                long readTimeout;
                if (queryTimeout != null && queryTimeout <= 0) {
                    readTimeout = 0L;
                } else {
                    readTimeout = Math.max(queryTimeout != null ? queryTimeout : 600000L, 600000L); // 至少10分钟
                }
                props.setProperty("oracle.jdbc.ReadTimeout", String.valueOf(readTimeout));
                
                // oracle.net.READ_TIMEOUT: 网络读取超时（毫秒）
                props.setProperty("oracle.net.READ_TIMEOUT", String.valueOf(readTimeout));
                
                // oracle.jdbc.defaultRowPrefetch: 行预取数量，减少网络往返次数
                props.setProperty("oracle.jdbc.defaultRowPrefetch", "50");
                
                // 启用TCP keepalive
                props.setProperty("oracle.net.keepAlive", "true");
                
                // oracle.net.TCP_NODELAY: 禁用Nagle算法，减少延迟
                props.setProperty("oracle.net.TCP_NODELAY", "true");
                
                // oracle.jdbc.TcpNoDelay: 同上，JDBC层面的TCP_NODELAY
                props.setProperty("oracle.jdbc.TcpNoDelay", "true");
                
                // oracle.net.recvBufferSize: 接收缓冲区大小（字节）
                props.setProperty("oracle.net.recvBufferSize", "32768"); // 32KB
                
                // oracle.net.sendBufferSize: 发送缓冲区大小（字节）
                props.setProperty("oracle.net.sendBufferSize", "32768"); // 32KB
                
                // oracle.net.retryCount: 网络重试次数
                props.setProperty("oracle.net.retryCount", "3");
                
                // oracle.net.retryDelay: 重试延迟（毫秒）
                props.setProperty("oracle.net.retryDelay", "1000");
                
                log.info("Oracle连接配置: CONNECT_TIMEOUT={}ms, ReadTimeout={}ms, keepAlive=true, TCP_NODELAY=true", 
                    connectionTimeout, readTimeout);
            }
            
            try {
                Connection conn = DriverManager.getConnection(url, props);
                conn.setAutoCommit(dto.getAutoCommit() != null ? dto.getAutoCommit() : true);
                // 统一设置 JDBC 网络超时（驱动支持时生效）。用于避免驱动/网络层的默认超时
                // 与前端/系统设置保持一致：0 表示永不超时
                applyJdbcNetworkTimeout(conn, dbType);
                if (attempt > 1) {
                    log.info("数据库连接成功（第{}次尝试）: host={}, port={}, database={}", 
                        attempt, dto.getHost(), dto.getPort(), dto.getDatabase());
                }
                return conn;
            } catch (SQLException e) {
                lastException = e;
                String errorMsg = e.getMessage();
                boolean shouldRetry = false;
                
                // 判断是否应该重试：网络相关错误可以重试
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
        ConnectionWrapper wrapper = connectionCache.get(connectionId);
        
        if (wrapper == null) {
            // 创建新连接
            synchronized (this) {
                // 双重检查，避免重复创建
                wrapper = connectionCache.get(connectionId);
                if (wrapper == null) {
                    try {
                        Connection conn = getConnection(dto, dbType);
                        // 验证连接是否真正可用
                        if (conn != null && !conn.isClosed()) {
                            try (java.sql.Statement stmt = conn.createStatement()) {
                                stmt.executeQuery(getTestSql(dbType)).close();
                            }
                        }
                        wrapper = new ConnectionWrapper(conn);
                        connectionCache.put(connectionId, wrapper);
                        log.debug("创建新连接并缓存: connectionId={}", connectionId);
                    } catch (SQLException e) {
                        // 如果连接失败，从缓存中移除
                        connectionCache.remove(connectionId);
                        throw e;
                    }
                }
            }
        }
        
        // 获取连接并更新最后访问时间
        Connection conn = wrapper.getConnection();
        
        // 验证连接是否仍然有效（仅在获取时验证，避免频繁验证）
        // 使用较短的超时时间（3秒），快速失败，避免长时间阻塞
        // 如果连接失效，立即重新创建，而不是等待长时间超时
        try {
            // 首先快速检查连接是否已关闭
            if (conn.isClosed()) {
                log.warn("缓存的连接已关闭，重新创建连接: connectionId={}", connectionId);
                connectionCache.remove(connectionId);
                try {
                    conn.close();
                } catch (SQLException ignored) {
                    // 忽略关闭失败的错误
                }
                // 创建新连接
                synchronized (this) {
                    wrapper = connectionCache.get(connectionId);
                    if (wrapper == null) {
                        conn = getConnection(dto, dbType);
                        wrapper = new ConnectionWrapper(conn);
                        connectionCache.put(connectionId, wrapper);
                        conn = wrapper.getConnection();
                    } else {
                        conn = wrapper.getConnection();
                    }
                }
            } else {
                // 使用较短的超时时间进行验证（3秒），快速失败
                // 这样可以避免在连接失效时长时间阻塞
                int validationTimeout = 3; // 统一使用3秒，快速失败
                if (!conn.isValid(validationTimeout)) {
                    log.warn("缓存的连接已失效，重新创建连接: connectionId={}", connectionId);
                    // 从缓存中移除
                    connectionCache.remove(connectionId);
                    try {
                        conn.close();
                    } catch (SQLException ignored) {
                        // 忽略关闭失败的错误
                    }
                    // 创建新连接
                    synchronized (this) {
                        // 再次检查，避免重复创建
                        wrapper = connectionCache.get(connectionId);
                        if (wrapper == null) {
                            conn = getConnection(dto, dbType);
                            wrapper = new ConnectionWrapper(conn);
                            connectionCache.put(connectionId, wrapper);
                            conn = wrapper.getConnection();
                        } else {
                            conn = wrapper.getConnection();
                        }
                    }
                }
                // @AI-Begin Gt7Rn 20260804 Claude
                else {
                    // 连接有效且复用：若上次执行失败遗留了 aborted 事务，先回滚清理，
                    // 避免下一条 SQL 因事务未清理而失败（如 PostgreSQL SQLState 25P02）
                    if (wrapper.isDirtyAfterError()) {
                        try {
                            conn.rollback();
                            log.debug("复用前回滚上次失败遗留的脏事务: connectionId={}", connectionId);
                        } catch (SQLException re) {
                            log.warn("复用前回滚脏事务失败: connectionId={}, err={}", connectionId, re.getMessage());
                        }
                        wrapper.clearDirtyAfterError();
                    }
                }
                // @AI-End Gt7Rn 20260804 Claude
            }
        } catch (SQLException e) {
            log.warn("验证连接失败，重新创建连接: connectionId={}, error={}", connectionId, e.getMessage());
            connectionCache.remove(connectionId);
            try {
                if (conn != null && !conn.isClosed()) {
                    conn.close();
                }
            } catch (SQLException ignored) {
                // 忽略关闭失败的错误
            }
            // 创建新连接
            synchronized (this) {
                wrapper = connectionCache.get(connectionId);
                if (wrapper == null) {
                    conn = getConnection(dto, dbType);
                    wrapper = new ConnectionWrapper(conn);
                    connectionCache.put(connectionId, wrapper);
                    conn = wrapper.getConnection();
                } else {
                    conn = wrapper.getConnection();
                }
            }
        }
        
        return conn;
    }

    // @AI-Begin Mk5Dq 20260804 Claude
    /**
     * 标记指定连接为脏：上次 SQL 执行失败，事务可能处于 aborted 状态。
     * 下次从缓存复用该连接时会先 rollback 清理，防止后续查询因事务未清理而失败（如 PostgreSQL 25P02）。
     */
    public void markConnectionDirty(Long connectionId) {
        ConnectionWrapper wrapper = connectionCache.get(connectionId);
        if (wrapper != null) {
            wrapper.markDirtyAfterError();
        }
    }
    // @AI-End Mk5Dq 20260804 Claude

    public void closeConnection(Long connectionId) {
        ConnectionWrapper wrapper = connectionCache.remove(connectionId);
        if (wrapper != null) {
            // 标记连接为待移除，防止清理任务同时操作
            wrapper.markForRemoval();
            
            // 等待一小段时间，让正在使用连接的线程完成操作
            // 注意：这里不等待太久，因为连接应该很快被释放
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            
            try {
                Connection conn = wrapper.connection;
                if (conn != null && !conn.isClosed()) {
                    conn.close();
                    log.debug("关闭连接: connectionId={}", connectionId);
                }
            } catch (SQLException e) {
                log.error("关闭连接失败: connectionId={}", connectionId, e);
            }
        }
    }
    
    public Jedis getJedis(ConnectionDTO dto) {
        return getJedis(dto, 0);
    }
    
    public Jedis getJedis(ConnectionDTO dto, int databaseIndex) {
        // 检查是否为集群模式，如果是集群模式但调用了这个方法，抛出异常
        if (isRedisCluster(dto)) {
            throw new UnsupportedOperationException("集群模式不支持单机Jedis操作，请使用getJedisCluster方法");
        }
        
        // 连接池的key需要包含host、port和password，确保不同密码的连接使用不同的连接池
        String password = dto.getPassword() != null ? dto.getPassword() : "";
        String key = dto.getHost() + ":" + dto.getPort() + ":" + password;
        // 使用完整的key字符串的hashCode作为缓存key
        JedisPool pool = redisPoolCache.computeIfAbsent((long) key.hashCode(), k -> {
            JedisPoolConfig config = new JedisPoolConfig();
            config.setMaxTotal(20); // 增加最大连接数，避免连接池耗尽
            config.setMaxIdle(10);
            config.setMinIdle(2);
            config.setTestOnBorrow(true);
            config.setTestOnReturn(false);
            config.setTestWhileIdle(true);
            config.setTestOnCreate(true);
            config.setMaxWait(Duration.ofMillis(5000)); // 增加等待时间
            // 如果提供了密码，创建带认证的连接池
            if (password != null && !password.trim().isEmpty()) {
                return new JedisPool(config, dto.getHost(), dto.getPort(), 3000, password);
            } else {
                return new JedisPool(config, dto.getHost(), dto.getPort(), 3000);
            }
        });
        Jedis jedis = pool.getResource();
        // 切换到指定的数据库
        if (databaseIndex >= 0 && databaseIndex <= 15) {
            jedis.select(databaseIndex);
        }
        return jedis;
    }
    
    /**
     * 获取JedisCluster（集群模式）
     */
    public JedisCluster getJedisCluster(ConnectionDTO dto) {
        String password = dto.getPassword() != null ? dto.getPassword() : "";
        String clusterNodes = getClusterNodes(dto);
        String key = clusterNodes + ":" + password;
        
        return redisClusterCache.computeIfAbsent((long) key.hashCode(), k -> {
            // 解析集群节点
            Set<HostAndPort> nodes = parseClusterNodes(clusterNodes);
            
            JedisPoolConfig poolConfig = new JedisPoolConfig();
            poolConfig.setMaxTotal(20);
            poolConfig.setMaxIdle(10);
            poolConfig.setMinIdle(2);
            poolConfig.setTestOnBorrow(true);
            poolConfig.setTestWhileIdle(true);
            poolConfig.setMaxWait(Duration.ofMillis(5000));
            
            // 创建JedisCluster
            if (password != null && !password.trim().isEmpty()) {
                return new JedisCluster(nodes, 3000, 3000, 5, password, poolConfig);
            } else {
                return new JedisCluster(nodes, 3000, 3000, 5, poolConfig);
            }
        });
    }
    
    /**
     * 检查是否为Redis集群模式
     */
    private boolean isRedisCluster(ConnectionDTO dto) {
        try {
            if (dto.getDynamicParams() == null) {
                return false;
            }
            
            Map<String, String> params = null;
            Object dynamicParams = dto.getDynamicParams();
            
            if (dynamicParams instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, String> mapParams = (Map<String, String>) dynamicParams;
                params = mapParams;
            } else if (dynamicParams instanceof String) {
                // 如果是字符串，尝试解析
                String strParams = (String) dynamicParams;
                if (strParams != null && !strParams.trim().isEmpty() && strParams.trim().startsWith("{")) {
                    try {
                        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
                        params = mapper.readValue(strParams, 
                            new com.fasterxml.jackson.core.type.TypeReference<Map<String, String>>() {});
                    } catch (Exception e) {
                        log.warn("解析dynamicParams字符串失败", e);
                    }
                }
            }
            
            if (params != null && !params.isEmpty()) {
                String clusterMode = params.get("redisClusterMode");
                boolean isCluster = "true".equals(clusterMode);
                log.debug("检查Redis集群模式: dynamicParams={}, redisClusterMode={}, isCluster={}", 
                    dto.getDynamicParams(), clusterMode, isCluster);
                return isCluster;
            }
        } catch (Exception e) {
            log.warn("检查Redis集群模式时发生异常", e);
        }
        return false;
    }
    
    /**
     * 获取集群节点配置
     */
    private String getClusterNodes(ConnectionDTO dto) {
        if (dto.getDynamicParams() == null) {
            return null;
        }
        
        Map<String, String> params = null;
        Object dynamicParams = dto.getDynamicParams();
        
        if (dynamicParams instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, String> mapParams = (Map<String, String>) dynamicParams;
            params = mapParams;
        } else if (dynamicParams instanceof String) {
            String strParams = (String) dynamicParams;
            if (strParams != null && !strParams.trim().isEmpty() && strParams.trim().startsWith("{")) {
                try {
                    com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
                    params = mapper.readValue(strParams, 
                        new com.fasterxml.jackson.core.type.TypeReference<Map<String, String>>() {});
                } catch (Exception e) {
                    log.warn("解析dynamicParams字符串失败", e);
                }
            }
        }
        
        if (params != null) {
            return params.get("redisClusterNodes");
        }
        return null;
    }
    
    /**
     * 解析集群节点字符串
     */
    private Set<HostAndPort> parseClusterNodes(String nodesStr) {
        Set<HostAndPort> nodes = new HashSet<>();
        if (nodesStr != null && !nodesStr.trim().isEmpty()) {
            String[] nodeStrs = nodesStr.split(",");
            for (String nodeStr : nodeStrs) {
                nodeStr = nodeStr.trim();
                if (!nodeStr.isEmpty()) {
                    String[] parts = nodeStr.split(":");
                    if (parts.length == 2) {
                        String host = parts[0].trim();
                        int port = Integer.parseInt(parts[1].trim());
                        nodes.add(new HostAndPort(host, port));
                    }
                }
            }
        }
        return nodes;
    }
    
    public ConnectionTestResult testRedisConnection(ConnectionDTO dto) {
        // 检查是否为集群模式
        boolean isCluster = isRedisCluster(dto);
        
        log.debug("测试Redis连接: host={}, port={}, isCluster={}, dynamicParams={}", 
            dto.getHost(), dto.getPort(), isCluster, dto.getDynamicParams());
        
        if (isCluster) {
            // 集群模式测试
            JedisCluster cluster = null;
            try {
                cluster = getJedisCluster(dto);
                // JedisCluster的ping方法返回String，但需要指定节点
                // 我们使用get方法测试连接
                cluster.get("__test_connection__");
                return ConnectionTestResult.success();
            } catch (redis.clients.jedis.exceptions.JedisConnectionException e) {
                log.error("Redis集群连接测试失败", e);
                String errorMessage = extractRedisErrorMessage(e);
                return ConnectionTestResult.error(errorMessage);
            } catch (Exception e) {
                log.error("Redis集群连接测试失败", e);
                String errorMessage = e.getMessage();
                if (errorMessage == null || errorMessage.trim().isEmpty()) {
                    errorMessage = "Redis集群连接失败: " + e.getClass().getSimpleName();
                }
                return ConnectionTestResult.error(errorMessage);
            } finally {
                if (cluster != null) {
                    try {
                        cluster.close();
                    } catch (Exception e) {
                        log.warn("关闭JedisCluster连接失败", e);
                    }
                }
            }
        } else {
            // 单机模式测试
            // 如果host是"cluster"占位符，说明应该是集群模式但配置有误
            if ("cluster".equals(dto.getHost())) {
                return ConnectionTestResult.error("检测到集群模式占位符，但dynamicParams中未找到redisClusterMode配置，请检查连接配置");
            }
            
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
                           "建议：\n" +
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
            // @AI-Begin Pg5Ts 20260717 Claude
            case POSTGRESQL:
                return "SELECT 1";
            // @AI-End Pg5Ts 20260717 Claude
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
     * 统一配置 JDBC 网络超时（JDBC 4.1+）。
     * - 0 表示永不超时
     * - 未配置时使用 10 分钟
     *
     * 说明：达梦等驱动在长 SQL 执行期间，可能存在默认 socket/read 超时导致 "Communication error"；
     * 这里用标准 API 做一层兜底，驱动不支持则忽略。
     */
    private void applyJdbcNetworkTimeout(Connection conn, DatabaseType dbType) {
        if (conn == null || dbType == null) {
            return;
        }
        Long queryTimeoutMs = getQueryConnectionTimeout();
        long networkTimeoutMs;
        if (queryTimeoutMs == null) {
            networkTimeoutMs = 600_000L; // 10分钟
        } else if (queryTimeoutMs <= 0) {
            networkTimeoutMs = 0L; // 永不超时
        } else {
            // 给网络层超时留一点余量，避免 queryTimeout 到点就被网络层提前掐断
            networkTimeoutMs = queryTimeoutMs + 30_000L;
        }
        try {
            // cleanupExecutor 实现了 Executor，可复用；只有在需要取消网络操作时才会用到
            conn.setNetworkTimeout(cleanupExecutor, (int) Math.min(Integer.MAX_VALUE, networkTimeoutMs));
            log.debug("设置 JDBC 网络超时: dbType={}, networkTimeoutMs={}", dbType, networkTimeoutMs);
        } catch (SQLFeatureNotSupportedException e) {
            log.debug("JDBC驱动不支持 setNetworkTimeout，忽略: dbType={}, err={}", dbType, e.getMessage());
        } catch (SQLException e) {
            log.debug("设置 JDBC 网络超时失败，忽略: dbType={}, err={}", dbType, e.getMessage());
        } catch (Exception e) {
            log.debug("设置 JDBC 网络超时发生异常，忽略: dbType={}, err={}", dbType, e.getMessage());
        }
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
    
    /**
     * 创建带超时设置的Statement
     * 用于防止长时间查询占用连接
     */
    public Statement createStatementWithTimeout(Connection conn, DatabaseType dbType) throws SQLException {
        Statement stmt = conn.createStatement();
        Long queryTimeout = getQueryConnectionTimeout();
        if (queryTimeout == null) {
            // 未配置时使用默认值（10分钟）
            stmt.setQueryTimeout(600);
        } else if (queryTimeout > 0) {
            // 前端/系统设置传入的为毫秒，>0 表示具体超时时间
            int timeoutSeconds = (int) (queryTimeout / 1000);
            // 对于Oracle，如果超时时间超过30分钟，限制为30分钟，避免过长阻塞
            if (dbType == DatabaseType.ORACLE && timeoutSeconds > 1800) {
                timeoutSeconds = 1800;
            }
            stmt.setQueryTimeout(timeoutSeconds);
        } else {
            // queryTimeout == 0 表示“永不超时”，按 JDBC 规范使用 0 代表无限等待
            stmt.setQueryTimeout(0);
        }
        return stmt;
    }
    
    /**
     * 创建带超时设置的PreparedStatement
     */
    public PreparedStatement prepareStatementWithTimeout(Connection conn, String sql, DatabaseType dbType) throws SQLException {
        PreparedStatement ps = conn.prepareStatement(sql);
        Long queryTimeout = getQueryConnectionTimeout();
        if (queryTimeout == null) {
            // 未配置时使用默认值（10分钟）
            ps.setQueryTimeout(600);
        } else if (queryTimeout > 0) {
            int timeoutSeconds = (int) (queryTimeout / 1000);
            if (dbType == DatabaseType.ORACLE && timeoutSeconds > 1800) {
                timeoutSeconds = 1800;
            }
            ps.setQueryTimeout(timeoutSeconds);
        } else {
            // 0 表示永不超时
            ps.setQueryTimeout(0);
        }
        return ps;
    }
    
    private String buildJdbcUrl(ConnectionDTO dto, DatabaseType dbType) {
        switch (dbType) {
            case ORACLE:
                // Oracle 支持两种连接格式：
                // 1. SID 格式：jdbc:oracle:thin:@host:port:sid
                // 2. 服务名格式：jdbc:oracle:thin:@//host:port/service_name
                // 由前端显式选择连接方式（connectType），不再靠字符串特征猜测
                String database = dto.getDatabase();
                if (database == null || database.trim().isEmpty()) {
                    throw new IllegalArgumentException("Oracle数据库连接需要指定SID或服务名");
                }
                // @AI-Begin Z9yTr 20260708 Claude
                // 优先使用显式的 connectType；为兼容旧数据，默认视为 SID
                String connectType = dto.getConnectType() != null ? dto.getConnectType() : "SID";
                if ("SERVICE_NAME".equals(connectType)) {
                    // 使用 TNS 描述符格式连接服务名，比 EZConnect @// 语法更稳定
                    // 解决 ojdbc8 21.x 在某些网络环境下 EZConnect Service Name 超时的问题
                    return String.format(
                        "jdbc:oracle:thin:@(DESCRIPTION=(CONNECT_TIMEOUT=%d)(RETRY_COUNT=3)(RETRY_DELAY=1)"
                            + "(ADDRESS_LIST=(ADDRESS=(PROTOCOL=TCP)(HOST=%s)(PORT=%d)))"
                            + "(CONNECT_DATA=(SERVICE_NAME=%s)))",
                        getConnectionTimeout() / 1000, dto.getHost(), dto.getPort(), database);
                } else {
                    // 使用 SID 格式（默认）
                    return String.format("jdbc:oracle:thin:@%s:%d:%s",
                        dto.getHost(), dto.getPort(), database);
                }
                // @AI-End Z9yTr 20260708 Claude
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
            // @AI-Begin Pg4Url 20260717 Claude
            case POSTGRESQL:
                // PostgreSQL: jdbc:postgresql://host:port/database?currentSchema=schema
                // schema 可选，默认 public；currentSchema 控制会话搜索路径
                if (dto.getHost() == null || dto.getHost().trim().isEmpty()) {
                    throw new IllegalArgumentException("PostgreSQL数据库连接需要指定主机地址");
                }
                if (dto.getPort() == null) {
                    throw new IllegalArgumentException("PostgreSQL数据库连接需要指定端口");
                }
                if (dto.getDatabase() == null || dto.getDatabase().trim().isEmpty()) {
                    throw new IllegalArgumentException("PostgreSQL数据库连接需要指定数据库名");
                }
                StringBuilder pgUrl = new StringBuilder();
                pgUrl.append("jdbc:postgresql://")
                        .append(dto.getHost().trim())
                        .append(":")
                        .append(dto.getPort())
                        .append("/")
                        .append(dto.getDatabase().trim());
                if (dto.getSchema() != null && !dto.getSchema().trim().isEmpty()) {
                    String encodedSchema = URLEncoder.encode(dto.getSchema().trim(), StandardCharsets.UTF_8);
                    pgUrl.append("?currentSchema=").append(encodedSchema);
                }
                return pgUrl.toString();
            // @AI-End Pg4Url 20260717 Claude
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

    // @AI-Begin m3q8w 20260512 @@Qoder
    /**
     * 构建 Kafka 客户端公共配置（Admin / Consumer / Producer 共用）。
     */
    public Properties buildBasePropertiesFromDto(ConnectionDTO dto, Integer saslUserIndex) {
        return KafkaClientPropertiesFactory.buildClientProperties(dto, saslUserIndex);
    }

    /**
     * 测试 Kafka 集群连通性（DescribeCluster）。
     */
    public ConnectionTestResult testKafkaConnection(ConnectionDTO dto) {
        AdminClient admin = null;
        try {
            Properties props = KafkaClientPropertiesFactory.buildClientProperties(dto, null);
            admin = AdminClient.create(props);
            admin.describeCluster(new DescribeClusterOptions().timeoutMs(10000))
                .clusterId()
                .get(12, TimeUnit.SECONDS);
            return ConnectionTestResult.success();
        } catch (Exception e) {
            log.error("Kafka 连接测试失败", e);
            String errorMessage = e.getMessage();
            if (errorMessage == null || errorMessage.trim().isEmpty()) {
                errorMessage = "无法连接到 Kafka 集群: " + e.getClass().getSimpleName();
            } else {
                errorMessage = "无法连接到 Kafka 集群: " + errorMessage;
            }
            return ConnectionTestResult.error(errorMessage);
        } finally {
            if (admin != null) {
                try {
                    admin.close();
                } catch (Exception closeEx) {
                    log.debug("关闭 AdminClient 时异常（忽略）: {}", closeEx.getMessage());
                }
            }
        }
    }
    // @AI-End m3q8w 20260512 @@Qoder

    /**
     * 初始化连接清理任务
     * 定期清理失效的连接，防止连接泄漏
     */
    @PostConstruct
    public void initConnectionCleanup() {
        cleanupExecutor.scheduleWithFixedDelay(this::cleanupInvalidConnections, 
            CONNECTION_CLEANUP_INTERVAL, CONNECTION_CLEANUP_INTERVAL, TimeUnit.MINUTES);
        log.info("连接清理任务已启动，清理间隔: {}分钟", CONNECTION_CLEANUP_INTERVAL);
    }
    
    /**
     * 清理失效的连接
     * 只清理真正空闲且无效的连接，避免关闭正在使用的连接导致数据丢失
     */
    private void cleanupInvalidConnections() {
        if (connectionCache.isEmpty()) {
            return;
        }
        
        int cleanedCount = 0;
        int skippedCount = 0;
        Iterator<Map.Entry<Long, ConnectionWrapper>> iterator = connectionCache.entrySet().iterator();
        
        while (iterator.hasNext()) {
            Map.Entry<Long, ConnectionWrapper> entry = iterator.next();
            Long connectionId = entry.getKey();
            ConnectionWrapper wrapper = entry.getValue();
            
            // 如果连接已被标记为待移除，跳过清理（由closeConnection处理）
            if (wrapper.isMarkedForRemoval()) {
                skippedCount++;
                continue;
            }
            
            // 只清理空闲时间超过阈值的连接
            long idleTime = wrapper.getIdleTime();
            if (idleTime < MAX_IDLE_TIME_MS) {
                // 连接最近被使用过，跳过清理
                continue;
            }
            
            Connection conn = wrapper.connection;
            try {
                // 检查连接是否已关闭
                if (conn == null || conn.isClosed()) {
                    iterator.remove();
                    cleanedCount++;
                    log.debug("清理已关闭的连接: connectionId={}", connectionId);
                    continue;
                }
                
                // 验证连接是否仍然有效（使用较短的超时时间，避免阻塞）
                // 注意：只在连接空闲且超过最大空闲时间时才验证
                // 使用非常短的超时时间（1秒），避免阻塞正在使用连接的线程
                if (!conn.isValid(1)) {
                    // 连接无效，标记为待移除并清理
                    wrapper.markForRemoval();
                    iterator.remove();
                    try {
                        conn.close();
                    } catch (SQLException ignored) {
                        // 忽略关闭失败的错误
                    }
                    cleanedCount++;
                    log.info("清理失效的空闲连接: connectionId={}, idleTime={}ms", 
                        connectionId, idleTime);
                } else {
                    // 连接仍然有效，但空闲时间较长，保留它
                    log.debug("连接仍然有效，保留: connectionId={}, idleTime={}ms", 
                        connectionId, idleTime);
                }
            } catch (SQLException e) {
                // 如果验证连接时出错，认为连接已失效，移除它
                wrapper.markForRemoval();
                iterator.remove();
                try {
                    if (conn != null && !conn.isClosed()) {
                        conn.close();
                    }
                } catch (SQLException ignored) {
                    // 忽略关闭失败的错误
                }
                cleanedCount++;
                log.warn("清理异常连接: connectionId={}, error={}", connectionId, e.getMessage());
            }
        }
        
        if (cleanedCount > 0) {
            log.info("连接清理完成: 清理了{}个失效连接，跳过了{}个连接，当前活跃连接数: {}", 
                cleanedCount, skippedCount, connectionCache.size());
        }
    }
    
    /**
     * 关闭清理任务
     */
    @PreDestroy
    public void shutdownConnectionCleanup() {
        cleanupExecutor.shutdown();
        try {
            if (!cleanupExecutor.awaitTermination(5, TimeUnit.SECONDS)) {
                cleanupExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            cleanupExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
        
        // 关闭所有缓存的连接
        for (Map.Entry<Long, ConnectionWrapper> entry : connectionCache.entrySet()) {
            try {
                ConnectionWrapper wrapper = entry.getValue();
                wrapper.markForRemoval();
                
                // 等待一小段时间，让正在使用连接的线程完成操作
                try {
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                
                Connection conn = wrapper.connection;
                if (conn != null && !conn.isClosed()) {
                    conn.close();
                }
            } catch (SQLException e) {
                log.warn("关闭连接失败: connectionId={}", entry.getKey(), e);
            }
        }
        connectionCache.clear();
        log.info("所有连接已关闭");
    }
}

