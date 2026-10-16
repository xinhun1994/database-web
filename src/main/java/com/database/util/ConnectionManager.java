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
// @AI-Begin n8Xq4 20260929 Claude Code
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
// @AI-End n8Xq4 20260929 Claude Code

import java.net.URLEncoder;
// @AI-Begin x9Kq5 20260929 Claude Code
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
// @AI-End x9Kq5 20260929 Claude Code
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
// @AI-Begin d8Lm4 20260929 Claude Code
import java.sql.DatabaseMetaData;
// @AI-End d8Lm4 20260929 Claude Code
import java.sql.DriverManager;
import java.sql.PreparedStatement;
// @AI-Begin k2Wp8 20260929 Claude Code
import java.sql.ResultSet;
// @AI-End k2Wp8 20260929 Claude Code
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Iterator;
import java.util.Comparator;
// @AI-Begin m4Xq9 20260929 Claude Code
import java.util.LinkedHashSet;
// @AI-End m4Xq9 20260929 Claude Code
// @AI-Begin f5Lp2 20260929 Claude Code
import java.util.Locale;
// @AI-End f5Lp2 20260929 Claude Code
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.stream.Collectors;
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
    // @AI-Begin v7Wp4 20260929 Claude Code
    // 改为包内可见：单测需要直接构造并读取其借出态
    static class ConnectionWrapper {
    // @AI-End v7Wp4 20260929 Claude Code
        private final Connection connection;
        private final AtomicLong lastAccessTime = new AtomicLong(System.currentTimeMillis());
        private volatile boolean markedForRemoval = false;
        // @AI-Begin k4Xp9 20260929 Claude Code
        // 在途操作计数：语句执行或结果集打开期间 >0，清理任务据此跳过，
        // 避免 isValid 探测占用正在执行长查询的物理连接、超时后误杀查询
        private final java.util.concurrent.atomic.AtomicInteger activeOperations =
                new java.util.concurrent.atomic.AtomicInteger(0);

        int enterUse() {
            return activeOperations.incrementAndGet();
        }

        void exitUse() {
            activeOperations.updateAndGet(v -> v > 0 ? v - 1 : 0);
        }

        boolean isActive() {
            return activeOperations.get() > 0;
        }
        // @AI-End k4Xp9 20260929 Claude Code
        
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
    // @AI-Begin A1sK3 20261016 Claude Code
    // 查询页签会话级缓存：键 = connectionId@sessionId。同一保存连接被多个查询页签使用时
    // 各持一条物理连接，事务/自动提交/会话级状态互不干扰；复用共享缓存的探测、脏回滚与空闲清理策略
    private final Map<String, ConnectionWrapper> sessionConnectionCache = new ConcurrentHashMap<>();

    /** 会话缓存键：包内可见，单测按同一规则构造键 */
    static String sessionKey(Long connectionId, String sessionId) {
        return connectionId + "@" + sessionId;
    }

    /** 会话键分段锁：与共享缓存共用同一组 stripes，按会话键散列 */
    private Object lockForSessionKey(String key) {
        return jdbcLocks[(int) Math.floorMod(key.hashCode(), jdbcLocks.length)];
    }
    // @AI-End A1sK3 20261016 Claude Code
    // @AI-Begin a9Xq4 20260929 Claude Code
    // JDBC 删除墓碑（有界）：delete 事务提交前窗口内，在途请求可能仍读到配置行；
    // 记录已关闭 id 使新建请求快速失败，杜绝孤儿物理连接。
    // 内部库自增 id 不复用；提交后迟到的在途请求由 TTL 兜底拦截
    private final Cache<Long, Boolean> jdbcDeleteTombstones = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(30, TimeUnit.MINUTES)
            .build();
    // @AI-End a9Xq4 20260929 Claude Code
    // @AI-Begin d6Kq2 20260929 Claude Code
    // JDBC 建连分段锁：网络建连只阻塞同 id（及同段）请求，不再用全局监视器拖垮无关连接
    private final Object[] jdbcLocks = newStripes(16);

    private static Object[] newStripes(int count) {
        Object[] locks = new Object[count];
        for (int i = 0; i < count; i++) {
            locks[i] = new Object();
        }
        return locks;
    }

    private Object lockFor(Long connectionId) {
        return jdbcLocks[(int) Math.floorMod(connectionId, jdbcLocks.length)];
    }
    // @AI-End d6Kq2 20260929 Claude Code
    // @AI-Begin r4Nx7 20260929 Claude Code
    // Redis 缓存键改为完整配置字符串（不再用 32 位 String.hashCode()），
    // 杜绝不同配置哈希碰撞后静默串用连接池/集群连接
    private final Map<String, JedisPool> redisPoolCache = new ConcurrentHashMap<>();
    private final Map<String, JedisCluster> redisClusterCache = new ConcurrentHashMap<>();
    // @AI-Begin k3Wm7 20260929 Claude Code
    // 驱逐墓碑：删除/改端点后短期保留键，拒绝在途请求按旧配置重建池，孤儿池才有了拦截点
    private final Cache<String, Boolean> redisEvictedTombstones = Caffeine.newBuilder()
            .expireAfterWrite(30, TimeUnit.SECONDS)
            .build();
    // 集群引导分段锁：网络 I/O 在锁内执行但不占用 ConcurrentHashMap 的 bin 锁，evict 不被阻塞
    private final Object[] clusterBootstrapLocks = createBootstrapLocks();

    private static Object[] createBootstrapLocks() {
        Object[] locks = new Object[16];
        for (int i = 0; i < locks.length; i++) {
            locks[i] = new Object();
        }
        return locks;
    }
    // @AI-End k3Wm7 20260929 Claude Code
    // @AI-End r4Nx7 20260929 Claude Code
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
                // @AI-Begin Vr7Py 20261009 Claude Code
                // 登录身份：仅显式选择 SYSDBA/SYSOPER 时追加 internal_logon，普通连接不设置
                applyOracleLoginRole(props, dto.getOracleLoginRole());
                // @AI-End Vr7Py 20261009 Claude Code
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
    
    // @AI-Begin b2Km7 20260929 Claude Code
    public Connection getConnection(Long connectionId, ConnectionDTO dto, DatabaseType dbType) throws SQLException {
        // 墓碑拦截必须在任何建连尝试之前，保证即时失败、不触网
        if (jdbcDeleteTombstones.getIfPresent(connectionId) != null) {
            throw new SQLException("连接配置已删除，请刷新连接列表后重试");
        }

        ConnectionWrapper wrapper = connectionCache.get(connectionId);
        if (wrapper == null || wrapper.isMarkedForRemoval()) {
            return createCachedConnection(connectionId, dto, dbType);
        }

        // 获取物理连接并更新最后访问时间；存活探测只针对物理连接
        Connection conn = wrapper.getConnection();
        boolean invalid = false;
        try {
            if (conn.isClosed()) {
                log.warn("缓存的连接已关闭，重新创建连接: connectionId={}", connectionId);
                invalid = true;
            } else if (!conn.isValid(3)) {
                // 统一使用3秒探测，快速失败，避免连接失效时长时间阻塞
                log.warn("缓存的连接已失效，重新创建连接: connectionId={}", connectionId);
                invalid = true;
            } else if (wrapper.isDirtyAfterError()) {
                // 连接有效且复用：若上次执行失败遗留 aborted 事务，先回滚清理
                try {
                    conn.rollback();
                    log.debug("复用前回滚上次失败遗留的脏事务: connectionId={}", connectionId);
                } catch (SQLException re) {
                    log.warn("复用前回滚脏事务失败: connectionId={}, err={}", connectionId, re.getMessage());
                }
                wrapper.clearDirtyAfterError();
            }
        } catch (SQLException e) {
            log.warn("验证连接失败，重新创建连接: connectionId={}, error={}", connectionId, e.getMessage());
            invalid = true;
        }

        if (invalid) {
            // 条件摘除：探测窗口内别的线程可能已经重建，不能顶掉新 wrapper 制造孤儿
            connectionCache.remove(connectionId, wrapper);
            closeJdbcQuietly(conn);
            return createCachedConnection(connectionId, dto, dbType);
        }

        // 返回在途跟踪代理：调用方无需任何改动，语句/结果集活动自动计入 wrapper
        return trackedConnection(wrapper);
    }

    /**
     * 在分段锁内完成“检查-建连-入缓存”闭环，并在 put 前复查墓碑。
     * closeConnection 同 id 的 remove 走同一把锁，二者不可能交错出孤儿 wrapper。
     */
    private Connection createCachedConnection(Long connectionId, ConnectionDTO dto, DatabaseType dbType)
            throws SQLException {
        if (jdbcDeleteTombstones.getIfPresent(connectionId) != null) {
            throw new SQLException("连接配置已删除，请刷新连接列表后重试");
        }
        synchronized (lockFor(connectionId)) {
            ConnectionWrapper existing = connectionCache.get(connectionId);
            if (existing != null && !existing.isMarkedForRemoval()) {
                return trackedConnection(existing);
            }
            Connection physical = getConnection(dto, dbType);
            boolean success = false;
            try {
                // 验证连接真正可用
                if (!physical.isClosed()) {
                    try (java.sql.Statement stmt = physical.createStatement()) {
                        stmt.executeQuery(getTestSql(dbType)).close();
                    }
                }
                // 建连期间连接可能恰好被删除：放弃物理连接并失败闭合
                if (jdbcDeleteTombstones.getIfPresent(connectionId) != null) {
                    throw new SQLException("连接配置刚被删除，请刷新连接列表后重试");
                }
                ConnectionWrapper newWrapper = new ConnectionWrapper(physical);
                connectionCache.put(connectionId, newWrapper);
                success = true;
                return trackedConnection(newWrapper);
            } finally {
                if (!success) {
                    connectionCache.remove(connectionId);
                    closeJdbcQuietly(physical);
                }
            }
        }
    }
    // @AI-End b2Km7 20260929 Claude Code

    // @AI-Begin B2tL4 20261016 Claude Code
    /**
     * 取查询页签的会话级连接：同一 (connectionId, sessionId) 永远复用同一条物理连接，
     * 不同 sessionId 之间物理隔离；有效性探测与脏事务回滚语义与共享缓存一致。
     */
    public Connection getSessionConnection(Long connectionId, String sessionId, ConnectionDTO dto, DatabaseType dbType) throws SQLException {
        // 墓碑拦截必须在任何建连尝试之前，保证即时失败、不触网
        if (jdbcDeleteTombstones.getIfPresent(connectionId) != null) {
            throw new SQLException("连接配置已删除，请刷新连接列表后重试");
        }
        String key = sessionKey(connectionId, sessionId);
        ConnectionWrapper wrapper = sessionConnectionCache.get(key);
        if (wrapper == null || wrapper.isMarkedForRemoval()) {
            return createSessionCachedConnection(connectionId, key, dto, dbType);
        }

        Connection conn = wrapper.getConnection();
        boolean invalid = false;
        try {
            if (conn.isClosed()) {
                invalid = true;
            } else if (!conn.isValid(3)) {
                invalid = true;
            } else if (wrapper.isDirtyAfterError()) {
                // 复用前回滚上次失败遗留的脏事务，避免 aborted 事务污染后续查询
                try {
                    conn.rollback();
                } catch (SQLException re) {
                    log.warn("复用会话连接前回滚脏事务失败: key={}, err={}", key, re.getMessage());
                }
                wrapper.clearDirtyAfterError();
            }
        } catch (SQLException e) {
            log.warn("验证会话连接失败，重新创建: key={}, error={}", key, e.getMessage());
            invalid = true;
        }

        if (invalid) {
            sessionConnectionCache.remove(key, wrapper);
            closeJdbcQuietly(conn);
            return createSessionCachedConnection(connectionId, key, dto, dbType);
        }
        return trackedConnection(wrapper);
    }

    /** 会话键锁内完成「检查-建连-入缓存」闭环，与共享路径同构；新连接初始 autoCommit 取连接配置值 */
    private Connection createSessionCachedConnection(Long connectionId, String key, ConnectionDTO dto, DatabaseType dbType)
            throws SQLException {
        if (jdbcDeleteTombstones.getIfPresent(connectionId) != null) {
            throw new SQLException("连接配置已删除，请刷新连接列表后重试");
        }
        synchronized (lockForSessionKey(key)) {
            ConnectionWrapper existing = sessionConnectionCache.get(key);
            if (existing != null && !existing.isMarkedForRemoval()) {
                return trackedConnection(existing);
            }
            Connection physical = getConnection(dto, dbType);
            boolean success = false;
            try {
                if (!physical.isClosed()) {
                    try (java.sql.Statement stmt = physical.createStatement()) {
                        stmt.executeQuery(getTestSql(dbType)).close();
                    }
                }
                if (jdbcDeleteTombstones.getIfPresent(connectionId) != null) {
                    throw new SQLException("连接配置刚被删除，请刷新连接列表后重试");
                }
                ConnectionWrapper newWrapper = new ConnectionWrapper(physical);
                sessionConnectionCache.put(key, newWrapper);
                success = true;
                return trackedConnection(newWrapper);
            } finally {
                if (!success) {
                    sessionConnectionCache.remove(key);
                    closeJdbcQuietly(physical);
                }
            }
        }
    }

    /** 标记指定页签会话连接为脏：下次复用前回滚清理，语义同 markConnectionDirty */
    public void markSessionConnectionDirty(Long connectionId, String sessionId) {
        ConnectionWrapper wrapper = sessionConnectionCache.get(sessionKey(connectionId, sessionId));
        if (wrapper != null) {
            wrapper.markDirtyAfterError();
        }
    }

    /**
     * 仅摘除某页签会话的坏缓存并关闭其物理连接（通信故障自愈），
     * 不动同连接的其他会话与共享缓存；不写删除墓碑，允许下次惰性重建。
     */
    public void evictSessionConnection(Long connectionId, String sessionId) {
        closeAndRemoveSession(sessionKey(connectionId, sessionId));
    }

    /** 会话键锁内摘除 wrapper；物理 close 放锁外，与共享路径同一节奏 */
    private void closeAndRemoveSession(String key) {
        ConnectionWrapper wrapper;
        synchronized (lockForSessionKey(key)) {
            wrapper = sessionConnectionCache.remove(key);
        }
        if (wrapper != null) {
            wrapper.markForRemoval();
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            closeJdbcQuietly(wrapper.connection);
        }
    }
    // @AI-End B2tL4 20261016 Claude Code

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

    // @AI-Begin d5Nq9 20260929 Claude Code
    public void closeConnection(Long connectionId) {
        // 墓碑必须无条件登记（即使当前无 wrapper），
        // 保证 delete 事务提交前窗口内的在途请求无法按旧 id 新建物理连接
        jdbcDeleteTombstones.put(connectionId, Boolean.TRUE);
        closeAndRemove(connectionId);
        // @AI-Begin C3uM5 20261016 Claude Code
        // 级联关闭该连接的全部页签会话连接，避免配置删除后会话物理连接成为孤儿
        String sessionPrefix = connectionId + "@";
        sessionConnectionCache.keySet().forEach(key -> {
            if (key.startsWith(sessionPrefix)) {
                closeAndRemoveSession(key);
            }
        });
        // @AI-End C3uM5 20261016 Claude Code
    }

    /**
     * 仅摘除坏缓存并关闭物理连接，不写删除墓碑。
     * 供瞬态通信故障的自愈路径使用：配置行仍然存在，下次取连接允许惰性重建，
     * 不能与“配置删除”语义混用，否则一次网络抖动会永久封死存活配置。
     */
    public void evictCachedConnection(Long connectionId) {
        closeAndRemove(connectionId);
    }

    /** 分段锁内摘除 wrapper；sleep 与物理 close 放在锁外，避免卡住同段其他 id。 */
    private void closeAndRemove(Long connectionId) {
        ConnectionWrapper wrapper;
        synchronized (lockFor(connectionId)) {
            wrapper = connectionCache.remove(connectionId);
        }
        if (wrapper != null) {
            // 标记连接为待移除，防止清理任务同时操作
            wrapper.markForRemoval();

            // 等待一小段时间，让已经拿到连接的线程完成操作
            // 注意：这里不等待太久，因为连接应该很快被释放；
            // sleep 与物理 close 都放在锁外——对端宕机时 close 可能卡 TCP 超时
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
    // @AI-End d5Nq9 20260929 Claude Code

    // @AI-Begin e7Kw2 20260929 Claude Code
    /**
     * 同 id 配置重新保存后清除删除墓碑；内部库自增主键不会复用，
     * 因此出现“同 id 新配置”只能是同一行被重新保存（或 delete 事务回滚），此时必须恢复借出。
     */
    public void clearConnectionTombstone(Long connectionId) {
        if (connectionId != null) {
            jdbcDeleteTombstones.invalidate(connectionId);
        }
    }

    /** 关闭物理 JDBC 连接时吞掉关闭异常，统一供失效/替换路径复用。 */
    private void closeJdbcQuietly(Connection conn) {
        if (conn == null) {
            return;
        }
        try {
            if (!conn.isClosed()) {
                conn.close();
            }
        } catch (SQLException ignored) {
            // 关闭失败不影响替换流程
        }
    }
    // @AI-End e7Kw2 20260929 Claude Code

    // @AI-Begin f4Xm8 20260929 Claude Code
    /**
     * 为缓存 wrapper 生成在途跟踪代理：语句执行与结果集打开期间自动占用活动计数，
     * 清理任务据此跳过；业务调用方拿到的仍是标准 JDBC 接口，无需任何改动。
     */
    Connection trackedConnection(final ConnectionWrapper wrapper) {
        final Connection physical = wrapper.connection;
        return (Connection) Proxy.newProxyInstance(
                ConnectionManager.class.getClassLoader(),
                jdbcProxyInterfaces(physical, Connection.class),
                new ConnectionTrackingHandler(wrapper, physical));
    }

    /** 缓存连接代理：close 映射为“归还缓存”，语句工厂与元数据入口产出跟踪对象。 */
    private static final class ConnectionTrackingHandler implements InvocationHandler {
        private final ConnectionWrapper wrapper;
        private final Connection physical;

        ConnectionTrackingHandler(ConnectionWrapper wrapper, Connection physical) {
            this.wrapper = wrapper;
            this.physical = physical;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            String name = method.getName();
            // 共享缓存连接不能被任一调用方物理关闭，否则掐断其他在途请求
            if ("close".equals(name)) {
                return null;
            }
            if ("createStatement".equals(name) || "prepareStatement".equals(name)
                    || "prepareCall".equals(name)) {
                Statement child = (Statement) invokeJdbc(method, physical, args);
                return trackedStatement(child, wrapper);
            }
            if ("getMetaData".equals(name)) {
                DatabaseMetaData child = (DatabaseMetaData) invokeJdbc(method, physical, args);
                return trackedMetaData(wrapper, child);
            }
            return invokeJdbc(method, physical, args);
        }
    }
    // @AI-End f4Xm8 20260929 Claude Code

    // @AI-Begin m8Lq5 20260929 Claude Code
    /** 为物理元数据对象生成跟踪代理：方法执行占用计数，返回的结果集把计数保持到关闭。 */
    private static DatabaseMetaData trackedMetaData(ConnectionWrapper wrapper, DatabaseMetaData physical) {
        return (DatabaseMetaData) Proxy.newProxyInstance(
                ConnectionManager.class.getClassLoader(),
                jdbcProxyInterfaces(physical, DatabaseMetaData.class),
                new MetaDataTrackingHandler(wrapper, physical));
    }

    /** 元数据代理：字典查询期间计入在途，避免长元数据操作被清理误杀。 */
    private static final class MetaDataTrackingHandler implements InvocationHandler, ResultSetOwner {
        private final ConnectionWrapper wrapper;
        private final DatabaseMetaData target;
        private final RsSlot current = new RsSlot();

        MetaDataTrackingHandler(ConnectionWrapper wrapper, DatabaseMetaData target) {
            this.wrapper = wrapper;
            this.target = target;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            wrapper.enterUse();
            Object result;
            try {
                result = invokeJdbc(method, target, args);
            } catch (Throwable t) {
                wrapper.exitUse();
                throw t;
            }
            if (result instanceof ResultSet) {
                // 计数转交给结果集：旧 RS 被替换时归还其计数，本次计数由新 RS 持有到关闭
                return current.replace((ResultSet) result, wrapper, this);
            }
            wrapper.exitUse();
            return result;
        }

        @Override
        public void onResultSetClose(ResultSetTrackingHandler handler) {
            if (current.handler == handler) {
                current.clear();
            }
        }
    }
    // @AI-End m8Lq5 20260929 Claude Code

    // @AI-Begin g9Lp3 20260929 Claude Code
    /**
     * 为物理语句生成跟踪代理：执行族方法占用活动计数；
     * executeQuery/execute 产出的结果集把计数保持到其关闭为止。
     */
    static Statement trackedStatement(final Statement target, final ConnectionWrapper wrapper) {
        return (Statement) Proxy.newProxyInstance(
                ConnectionManager.class.getClassLoader(),
                jdbcProxyInterfaces(target, Statement.class),
                new StatementTrackingHandler(wrapper, target));
    }

    /** 语句代理：按 JDBC 生命周期把执行与结果集活动计入 wrapper。 */
    private static final class StatementTrackingHandler implements InvocationHandler, ResultSetOwner {
        private final ConnectionWrapper wrapper;
        private final Statement target;
        // 当前结果集与自动生成键各自独立，互不顶替
        private final RsSlot current = new RsSlot();
        private final RsSlot generated = new RsSlot();
        // KEEP_CURRENT_RESULT 保留下来的、以及所有在途结果集的兜底清单
        private final java.util.List<ResultSetTrackingHandler> openRs = new java.util.ArrayList<>();

        StatementTrackingHandler(ConnectionWrapper wrapper, Statement target) {
            this.wrapper = wrapper;
            this.target = target;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            String name = method.getName();
            switch (name) {
                case "close":
                    detachAll();
                    target.close();
                    return null;
                case "executeQuery":
                    return handleExecuteQuery(method, args);
                case "execute":
                    return handleExecute(method, args);
                case "executeUpdate":
                case "executeLargeUpdate":
                case "executeBatch":
                case "executeLargeBatch":
                    wrapper.enterUse();
                    try {
                        return invokeJdbc(method, target, args);
                    } finally {
                        wrapper.exitUse();
                    }
                case "getResultSet":
                    if (current.proxy != null) {
                        return current.proxy;
                    }
                    ResultSet lazyRs = (ResultSet) invokeJdbc(method, target, args);
                    if (lazyRs == null) {
                        return null;
                    }
                    wrapper.enterUse();
                    return current.replace(lazyRs, wrapper, this);
                case "getGeneratedKeys":
                    if (generated.proxy != null) {
                        return generated.proxy;
                    }
                    ResultSet gk = (ResultSet) invokeJdbc(method, target, args);
                    if (gk == null) {
                        return null;
                    }
                    wrapper.enterUse();
                    return generated.replace(gk, wrapper, this);
                case "getMoreResults":
                    return handleGetMoreResults(method, args);
                default:
                    return invokeJdbc(method, target, args);
            }
        }

        private Object handleExecuteQuery(Method method, Object[] args) throws Throwable {
            wrapper.enterUse();
            try {
                ResultSet physical = (ResultSet) invokeJdbc(method, target, args);
                return current.replace(physical, wrapper, this);
            } catch (Throwable t) {
                wrapper.exitUse();
                throw t;
            }
        }

        private Object handleExecute(Method method, Object[] args) throws Throwable {
            wrapper.enterUse();
            Boolean hasResultSet;
            try {
                hasResultSet = (Boolean) invokeJdbc(method, target, args);
            } catch (Throwable t) {
                wrapper.exitUse();
                throw t;
            }
            ResultSet physical;
            try {
                physical = target.getResultSet();
            } catch (Throwable t) {
                wrapper.exitUse();
                throw t;
            }
            if (physical != null) {
                current.replace(physical, wrapper, this);
            } else {
                wrapper.exitUse();
            }
            return hasResultSet;
        }

        private Object handleGetMoreResults(Method method, Object[] args) throws Throwable {
            int mode = (args != null && args.length == 1)
                    ? (Integer) args[0] : Statement.CLOSE_CURRENT_RESULT;
            boolean more = (Boolean) invokeJdbc(method, target, args);
            if (mode == Statement.KEEP_CURRENT_RESULT) {
                // 旧结果集保留可访问、继续计数；仅当存在下一结果时再为其登记一份计数
                if (more && target.getResultSet() != null) {
                    promoteKeptCurrent(target.getResultSet());
                }
                return more;
            }
            // CLOSE_CURRENT_RESULT / CLOSE_ALL_RESULTS：关闭并摘除当前结果集
            if (current.handler != null) {
                current.handler.detach();
                openRs.remove(current.handler);
                current.clear();
            }
            if (more && target.getResultSet() != null) {
                wrapper.enterUse();
                current.replace(target.getResultSet(), wrapper, this);
            }
            return more;
        }

        /** 旧 current 保留在 openRs 中，新结果集成为 current；旧代理关闭时不会清掉新槽。 */
        private void promoteKeptCurrent(ResultSet nextPhysical) {
            ResultSetTrackingHandler previous = current.handler;
            wrapper.enterUse();
            ResultSetTrackingHandler next = new ResultSetTrackingHandler(wrapper, nextPhysical, this);
            openRs.add(next);
            current.set(next);
            if (previous != null) {
                openRs.add(previous);
            }
        }

        private void detachAll() {
            if (current.handler != null) {
                current.handler.detach();
                current.clear();
            }
            if (generated.handler != null) {
                generated.handler.detach();
                generated.clear();
            }
            for (ResultSetTrackingHandler handler : openRs) {
                handler.detach();
            }
            openRs.clear();
        }

        @Override
        public void onResultSetClose(ResultSetTrackingHandler handler) {
            openRs.remove(handler);
            if (current.handler == handler) {
                current.clear();
            }
            if (generated.handler == handler) {
                generated.clear();
            }
        }
    }
    // @AI-End g9Lp3 20260929 Claude Code

    // @AI-Begin h3Kq7 20260929 Claude Code
    /** 结果集代理：close/detach 时归还一次活动计数，并通知所属语句或元数据对象清槽。 */
    static final class ResultSetTrackingHandler implements InvocationHandler {
        private final ConnectionWrapper wrapper;
        private final ResultSet target;
        private final ResultSetOwner owner;
        private boolean closed;
        private boolean detached;

        ResultSetTrackingHandler(ConnectionWrapper wrapper, ResultSet target, ResultSetOwner owner) {
            this.wrapper = wrapper;
            this.target = target;
            this.owner = owner;
        }

        ResultSet newProxy() {
            return (ResultSet) Proxy.newProxyInstance(
                    ConnectionManager.class.getClassLoader(),
                    jdbcProxyInterfaces(target, ResultSet.class), this);
        }

        /**
         * 被语句重执行/关闭或元数据替换时调用：物理结果集已被驱动处理，
         * 只归还计数；之后调用方再 close 旧代理必须是幂等 no-op。
         */
        void detach() {
            if (!closed && !detached) {
                detached = true;
                wrapper.exitUse();
            }
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if ("close".equals(method.getName())) {
                if (!closed) {
                    closed = true;
                    if (!detached) {
                        wrapper.exitUse();
                        if (owner != null) {
                            owner.onResultSetClose(this);
                        }
                    }
                }
                target.close();
                return null;
            }
            return invokeJdbc(method, target, args);
        }
    }
    // @AI-End h3Kq7 20260929 Claude Code

    // @AI-Begin j6Wn4 20260929 Claude Code
    /** 结果集关闭回调：语句与元数据对象各自实现槽位清理。 */
    private interface ResultSetOwner {
        void onResultSetClose(ResultSetTrackingHandler handler);
    }

    /** 语句/元数据持有的“当前结果集”槽：handler 与代理成对保存。 */
    private static final class RsSlot {
        private ResultSetTrackingHandler handler;
        private ResultSet proxy;

        private void set(ResultSetTrackingHandler newHandler) {
            this.handler = newHandler;
            this.proxy = newHandler.newProxy();
        }

        private void clear() {
            this.handler = null;
            this.proxy = null;
        }

        /**
         * 用新物理结果集替换槽位；在途计数由调用方负责登记，这里只做旧 RS 摘除与包装，
         * 保证“执行前 enterUse”登记的那一份计数原样转交给结果集，不重复计数。
         */
        private ResultSet replace(ResultSet physical, ConnectionWrapper wrapper, ResultSetOwner owner) {
            if (handler != null) {
                handler.detach();
            }
            ResultSetTrackingHandler newHandler = new ResultSetTrackingHandler(wrapper, physical, owner);
            set(newHandler);
            return proxy;
        }
    }

    /** 反射调用并拆包 InvocationTargetException，让真实业务异常原样抛出。 */
    private static Object invokeJdbc(Method method, Object target, Object[] args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw e.getTargetException();
        }
    }

    /**
     * 收集目标对象实现的、属于指定 JDBC 基类型的全部接口，
     * 保证 PreparedStatement 等子类型不会被降级成 Statement。
     */
    private static Class<?>[] jdbcProxyInterfaces(Object target, Class<?> baseType) {
        Set<Class<?>> interfaces = new LinkedHashSet<>();
        Class<?> current = target.getClass();
        while (current != null) {
            for (Class<?> iface : current.getInterfaces()) {
                if (baseType.isAssignableFrom(iface)) {
                    interfaces.add(iface);
                }
            }
            current = current.getSuperclass();
        }
        if (interfaces.isEmpty()) {
            interfaces.add(baseType);
        }
        return interfaces.toArray(new Class<?>[0]);
    }
    // @AI-End j6Wn4 20260929 Claude Code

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
        // @AI-Begin d4Xp7 20260929 Claude Code
        // 取池键与驱逐键统一走同一编码器，避免两处各写一份拼接产生分歧
        String key = standalonePoolKey(dto.getHost(), dto.getPort(), password);
        // @AI-End d4Xp7 20260929 Claude Code
        // @AI-Begin f7Wk9 20260929 Claude Code
        // 以完整配置字符串作为缓存键，避免 hashCode 碰撞串用连接池
        // @AI-Begin p2Xq9 20260929 Claude Code
        // 墓碑检查：删除/改端点后的在途请求不能再按旧配置建池
        rejectIfTombstoned(key);
        // @AI-End p2Xq9 20260929 Claude Code
        JedisPool pool = redisPoolCache.computeIfAbsent(key, k -> {
        // @AI-End f7Wk9 20260929 Claude Code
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
        // @AI-Begin n6Kp4 20260929 Claude Code
        // 二次检查：防止“检查后、入缓存前”驱逐恰好发生，导致墓碑下出现重建池
        if (redisEvictedTombstones.getIfPresent(key) != null) {
            JedisPool removed = redisPoolCache.remove(key);
            if (removed != null) {
                closeQuietly(removed);
            }
            throw new redis.clients.jedis.exceptions.JedisConnectionException(
                    "连接配置刚被删除或修改，请稍后重试");
        }
        // @AI-End n6Kp4 20260929 Claude Code
        Jedis jedis = pool.getResource();
        // 切换到指定的数据库
        if (databaseIndex >= 0 && databaseIndex <= 15) {
            // @AI-Begin t3Zn8 20260929 Claude Code
            // select 失败（服务端 DB 数不足）必须归还已借出连接，否则该资源永久泄漏直至池耗尽
            try {
                jedis.select(databaseIndex);
            } catch (RuntimeException ex) {
                try {
                    jedis.close();
                } catch (Exception ignored) {
                    // 归还失败也无能为力，不能掩盖原始异常
                }
                throw ex;
            }
            // @AI-End t3Zn8 20260929 Claude Code
        }
        return jedis;
    }
    
    /**
     * 获取JedisCluster（集群模式）
     */
    public JedisCluster getJedisCluster(ConnectionDTO dto) {
        String password = dto.getPassword() != null ? dto.getPassword() : "";
        String clusterNodes = getClusterNodes(dto);
        // @AI-Begin w8Qn3 20260929 Claude Code
        String key = clusterCacheKey(clusterNodes, password);
        // @AI-End w8Qn3 20260929 Claude Code

        JedisCluster cached = redisClusterCache.get(key);
        if (cached != null) {
            return cached;
        }
        // @AI-Begin r4Kp8 20260929 Claude Code
        // 网络引导移出 computeIfAbsent，改走自有分段锁：evict 的 remove 不再被 bin 锁阻塞，
        // 避免 delete/update 事务被数十秒的引导拖住
        synchronized (clusterBootstrapLocks[lockIndex(key)]) {
            JedisCluster existing = redisClusterCache.get(key);
            if (existing != null) {
                return existing;
            }
            rejectIfTombstoned(key);
            JedisCluster cluster = createJedisCluster(parseClusterNodes(clusterNodes), password);
            JedisCluster raced = redisClusterCache.putIfAbsent(key, cluster);
            if (raced != null) {
                // 并发引导落败：丢弃本实例，复用已入缓存者
                closeQuietly(cluster);
                return raced;
            }
            // 引导期间恰好被驱逐：移除本实例并按墓碑语义失败
            if (redisEvictedTombstones.getIfPresent(key) != null) {
                redisClusterCache.remove(key);
                closeQuietly(cluster);
                rejectIfTombstoned(key);
            }
            return cluster;
        }
        // @AI-End r4Kp8 20260929 Claude Code
    }

    // @AI-Begin k7Wm2 20260929 Claude Code
    /**
     * 构造并校验 JedisCluster。
     * 构造后若拓扑为空（所有种子不可达/无法解析）则关闭并抛出，调用方不会写入缓存，
     * 节点恢复后下次调用可重新引导，避免空壳毒实例永驻且永不自愈。
     */
    private JedisCluster createJedisCluster(Set<HostAndPort> nodes, String password) {
        JedisPoolConfig poolConfig = new JedisPoolConfig();
        poolConfig.setMaxTotal(20);
        poolConfig.setMaxIdle(10);
        poolConfig.setMinIdle(2);
        poolConfig.setTestOnBorrow(true);
        poolConfig.setTestWhileIdle(true);
        poolConfig.setMaxWait(Duration.ofMillis(5000));

        String clusterPassword = password != null && !password.trim().isEmpty() ? password : null;
        JedisCluster cluster = new JedisCluster(nodes, 3000, 3000, 5, clusterPassword, poolConfig);
        if (cluster.getClusterNodes().isEmpty()) {
            closeQuietly(cluster);
            throw new redis.clients.jedis.exceptions.JedisConnectionException(
                    "所有 Redis 集群种子节点均不可达或无法解析节点配置，本次不缓存连接，请在节点恢复后重试");
        }
        return cluster;
    }
    // @AI-End k7Wm2 20260929 Claude Code

    // @AI-Begin g4Xn8 20260929 Claude Code
    /** 命中驱逐墓碑则快速失败，阻止按已删除/旧端点重建 Redis 资源。 */
    private void rejectIfTombstoned(String key) {
        if (redisEvictedTombstones.getIfPresent(key) != null) {
            throw new redis.clients.jedis.exceptions.JedisConnectionException(
                    "连接配置刚被删除或修改，请稍后重试");
        }
    }

    /** 按键稳定映射到分段引导锁。 */
    private static int lockIndex(String key) {
        return Math.floorMod(key.hashCode(), 16);
    }
    // @AI-End g4Xn8 20260929 Claude Code

    // @AI-Begin k8Yp3 20260929 Claude Code
    /**
     * 给单个字段加长度前缀：长度 + ":" + 内容。
     * 长度前缀使拼接结果对任意字符（含分隔符本身）都是单射，杜绝分隔符注入碰撞。
     */
    private static String lengthPrefixed(String value) {
        String v = value != null ? value : "";
        return v.length() + ":" + v;
    }

    /** 单机 Redis 连接池键：host、port、password 完全一致才共享连接池。包内可见以便单测。 */
    static String standalonePoolKey(String host, int port, String password) {
        return lengthPrefixed(host) + "|" + port + "|" + lengthPrefixed(password);
    }

    /** 集群 Redis 连接缓存键：规范化节点串 + password。 */
    static String clusterCacheKey(String nodes, String password) {
        // @AI-Begin w4Xq8 20260929 Claude Code
        // 先归一化节点串：同一物理集群的顺序/空格/结尾逗号变体生成同一个键，杜绝重复建池与误驱逐
        return lengthPrefixed(normalizeClusterNodes(nodes)) + "|" + lengthPrefixed(password);
        // @AI-End w4Xq8 20260929 Claude Code
    }
    // @AI-End k8Yp3 20260929 Claude Code

    // @AI-Begin t2Kq6 20260929 Claude Code
    /**
     * 返回指定 Redis 配置对应的缓存键（自动区分集群/单机）。
     * 供编辑连接时比较新旧端点：端点未变则无需驱逐，避免无谓关闭共享池。
     */
    public String redisEndpointKey(ConnectionDTO dto) {
        if (isRedisCluster(dto)) {
            return clusterCacheKey(getClusterNodes(dto), dto.getPassword());
        }
        return standalonePoolKey(dto.getHost(), dto.getPort(), dto.getPassword());
    }
    // @AI-End t2Kq6 20260929 Claude Code

    // @AI-Begin g9Kq4 20260929 Claude Code
    /**
     * 驱逐并关闭指定 Redis 配置对应的单机连接池或集群连接。
     * 在连接被编辑或删除前调用；池会在下次使用时按需重建。
     * 注意：host:port:password 完全相同的多个连接共享一个池，关闭后其他共享方下次操作会
     * 自行重建，仅极短暂、可自愈。
     */
    public void evictRedis(ConnectionDTO dto) {
        // @AI-Begin t8Wn2 20260929 Claude Code
        // 删除键统一取 redisEndpointKey，与取池路径完全一致，杜绝驱逐错缓存或漏驱逐；
        // 同时写入墓碑：删除/改端点后的在途请求不能按旧键重建出无法回收的孤儿池
        if (isRedisCluster(dto)) {
            String key = redisEndpointKey(dto);
            JedisCluster cluster = redisClusterCache.remove(key);
            redisEvictedTombstones.put(key, Boolean.TRUE);
            if (cluster != null) {
                closeQuietly(cluster);
            }
        } else {
            String key = redisEndpointKey(dto);
            JedisPool pool = redisPoolCache.remove(key);
            redisEvictedTombstones.put(key, Boolean.TRUE);
            if (pool != null) {
                closeQuietly(pool);
            }
        }
        // @AI-End t8Wn2 20260929 Claude Code
    }
    // @AI-End g9Kq4 20260929 Claude Code

    // @AI-Begin b8Rm2 20260929 Claude Code
    /** 安静关闭单机连接池，失败仅记录日志。 */
    private void closeQuietly(JedisPool pool) {
        try {
            pool.close();
        } catch (Exception e) {
            log.warn("关闭 Redis 连接池失败", e);
        }
    }

    /** 安静关闭集群连接，失败仅记录日志。 */
    private void closeQuietly(JedisCluster cluster) {
        try {
            cluster.close();
        } catch (Exception e) {
            log.warn("关闭 Redis 集群连接失败", e);
        }
    }
    // @AI-End b8Rm2 20260929 Claude Code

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
    // @AI-Begin m6Lq9 20260929 Claude Code
    // 改为静态：归一化与缓存键计算均为无状态纯函数，需要在静态上下文中复用同一解析口径。
    // 解析是“全函数”：端口非数字/越界的段直接忽略而非抛 NumberFormatException——
    // 删除、编辑都必须计算缓存键，抛异常会把已落库的畸形记录封死成无法删除
    private static Set<HostAndPort> parseClusterNodes(String nodesStr) {
        Set<HostAndPort> nodes = new HashSet<>();
        if (nodesStr != null && !nodesStr.trim().isEmpty()) {
            String[] nodeStrs = nodesStr.split(",");
            for (String nodeStr : nodeStrs) {
                nodeStr = nodeStr.trim();
                if (!nodeStr.isEmpty()) {
                    String[] parts = nodeStr.split(":");
                    if (parts.length == 2) {
                        String host = parts[0].trim();
                        Integer port = tryParsePort(parts[1].trim());
                        if (port != null) {
                            nodes.add(new HostAndPort(host, port));
                        }
                    }
                }
            }
        }
        return nodes;
    }

    /** 解析端口：合法 1-65535 返回，否则返回 null（不抛异常）。 */
    private static Integer tryParsePort(String text) {
        try {
            int port = Integer.parseInt(text);
            return port >= 1 && port <= 65535 ? port : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
    // @AI-End m6Lq9 20260929 Claude Code

    /**
     * 归一化集群节点串：解析后按 host、port 排序再以固定分隔符拼接。
     * 节点重排、逗号后空格、结尾多余逗号等同一物理集群的不同写法归一为同一字符串，
     * 避免重复创建 JedisCluster，也使“仅整理节点文本”的编辑不再被误判为端点变化而驱逐。
     */
    // @AI-Begin v3Qw7 20260929 Claude Code
    // host 折叠为小写：DNS 主机名大小写不敏感，不折叠会对同一集群重复建池，
    // 且大小写-only 编辑会触发误驱逐
    private static String normalizeClusterNodes(String raw) {
        return parseClusterNodes(raw).stream()
                .sorted(Comparator.comparing((HostAndPort hp) -> hp.getHost().toLowerCase(Locale.ROOT))
                        .thenComparingInt(HostAndPort::getPort))
                .map(hp -> hp.getHost().toLowerCase(Locale.ROOT) + ":" + hp.getPort())
                .collect(Collectors.joining(","));
    }
    // @AI-End v3Qw7 20260929 Claude Code

    // @AI-Begin q9Xn5 20260929 Claude Code
    /**
     * 严格校验集群节点串（保存入口使用）。
     * 逐段检查 host:port：空段（尾逗号等）允许跳过；任一非空段格式错误、host 为空、
     * 端口非数字或越界都抛 IllegalArgumentException；最终至少要存在一个合法节点。
     * 与 parseClusterNodes 的“容错忽略”不同，此处必须让用户显式改正笔误，避免毒记录落库。
     */
    public static void validateClusterNodesText(String nodes) {
        boolean hasValidNode = false;
        if (nodes != null) {
            for (String segment : nodes.split(",")) {
                String nodeStr = segment.trim();
                if (nodeStr.isEmpty()) {
                    continue;
                }
                String[] parts = nodeStr.split(":");
                if (parts.length != 2) {
                    throw new IllegalArgumentException(
                            "集群节点配置不合法：节点 [" + nodeStr + "] 必须是 host:port 形式");
                }
                String host = parts[0].trim();
                if (host.isEmpty()) {
                    throw new IllegalArgumentException(
                            "集群节点配置不合法：节点 [" + nodeStr + "] 的主机地址不能为空");
                }
                Integer port = tryParsePort(parts[1].trim());
                if (port == null) {
                    throw new IllegalArgumentException(
                            "集群节点配置不合法：节点 [" + nodeStr + "] 的端口必须是 1-65535 的数字");
                }
                hasValidNode = true;
            }
        }
        if (!hasValidNode) {
            throw new IllegalArgumentException(
                    "集群节点配置不合法：至少需要一个 host:port 形式的节点（端口范围 1-65535）");
        }
    }
    // @AI-End q9Xn5 20260929 Claude Code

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
            }
            // @AI-Begin J0dE1 20260921 Claude Code
            // 注意：这里的 JedisCluster 来自 redisClusterCache 缓存的共享实例，
            // 绝不能在 finally 中 close——close 会销毁全应用共享连接，且缓存不会重建已关闭实例
            // @AI-End J0dE1 20260921 Claude Code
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
    
    // @AI-Begin Ws4Qz 20261009 Claude Code
    /**
     * 按 Oracle 登录身份设置连接属性 internal_logon。
     *
     * 驱动真正读取的属性键是 internal_logon，取值为 sysdba/sysoper（用户名仍需为 SYS）；
     * 常见的 sysdba=true 写法驱动并不读取，会被静默忽略。DEFAULT、空值或非法值一律不设置，
     * 避免普通连接被改变登录语义。
     */
    static void applyOracleLoginRole(Properties props, String oracleLoginRole) {
        if (props == null || oracleLoginRole == null) {
            return;
        }
        String role = oracleLoginRole.trim();
        if ("SYSDBA".equalsIgnoreCase(role)) {
            props.setProperty("internal_logon", "sysdba");
            log.info("Oracle 以 SYSDBA 身份登录");
        } else if ("SYSOPER".equalsIgnoreCase(role)) {
            props.setProperty("internal_logon", "sysoper");
            log.info("Oracle 以 SYSOPER 身份登录");
        }
    }
    // @AI-End Ws4Qz 20261009 Claude Code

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
        // @AI-Begin D4vN6 20261016 Claude Code
        // 原「共享缓存为空即返回」会跳过页签会话缓存清理，拆为两段独立清理
        if (connectionCache.isEmpty()) {
            cleanupInvalidSessionConnections();
            return;
        }
        // @AI-End D4vN6 20261016 Claude Code

        int cleanedCount = 0;
        int skippedCount = 0;

        for (Map.Entry<Long, ConnectionWrapper> entry : connectionCache.entrySet()) {
            Long connectionId = entry.getKey();
            ConnectionWrapper wrapper = entry.getValue();

            // 如果连接已被标记为待移除，跳过清理（由closeConnection处理）
            if (wrapper.isMarkedForRemoval()) {
                skippedCount++;
                continue;
            }

            // @AI-Begin h7Xk2 20260929 Claude Code
            // 在途连接（长 SQL 执行中、流式结果集未关闭）必须整体跳过：
            // isValid 探测要占用同一条物理连接，忙碌时探测会排队超时返回 false，
            // 旧代码据此误关 socket，把运行超过 30 分钟的业务查询直接掐断
            if (wrapper.isActive()) {
                skippedCount++;
                continue;
            }
            // @AI-End h7Xk2 20260929 Claude Code

            // 只清理空闲时间超过阈值的连接
            long idleTime = wrapper.getIdleTime();
            if (idleTime < MAX_IDLE_TIME_MS) {
                // 连接最近被使用过，跳过清理
                continue;
            }

            // @AI-Begin k8Xm4 20260929 Claude Code
            if (evictIdleIfInvalid(connectionId, wrapper, idleTime)) {
                cleanedCount++;
            }
            // @AI-End k8Xm4 20260929 Claude Code
        }

        if (cleanedCount > 0) {
            log.info("连接清理完成: 清理了{}个失效连接，跳过了{}个连接，当前活跃连接数: {}",
                cleanedCount, skippedCount, connectionCache.size());
        }
        // @AI-Begin E5wO7 20261016 Claude Code
        cleanupInvalidSessionConnections();
        // @AI-End E5wO7 20261016 Claude Code
    }

    // @AI-Begin F6xP8 20261016 Claude Code
    /** 清理页签会话缓存中空闲且失效的连接，策略与共享缓存一致（跳过在途与未达空闲阈值的连接） */
    private void cleanupInvalidSessionConnections() {
        if (sessionConnectionCache.isEmpty()) {
            return;
        }
        int cleanedCount = 0;
        int skippedCount = 0;
        for (Map.Entry<String, ConnectionWrapper> entry : sessionConnectionCache.entrySet()) {
            String key = entry.getKey();
            ConnectionWrapper wrapper = entry.getValue();
            // 已标记待移除或在途（长 SQL/流式结果集）的会话连接必须跳过，避免误杀
            if (wrapper.isMarkedForRemoval() || wrapper.isActive()) {
                skippedCount++;
                continue;
            }
            long idleTime = wrapper.getIdleTime();
            if (idleTime < MAX_IDLE_TIME_MS) {
                continue;
            }
            if (evictIdleSessionIfInvalid(key, wrapper, idleTime)) {
                cleanedCount++;
            }
        }
        if (cleanedCount > 0) {
            log.info("会话连接清理完成: 清理{}个失效连接，跳过{}个，当前会话连接数: {}",
                cleanedCount, skippedCount, sessionConnectionCache.size());
        }
    }

    /** 会话版空闲失效摘除：探测与条件摘除在同一把会话键锁内完成，物理关闭放锁外 */
    private boolean evictIdleSessionIfInvalid(String key, ConnectionWrapper wrapper, long idleTime) {
        Connection conn = wrapper.connection;
        boolean detached;
        synchronized (lockForSessionKey(key)) {
            if (wrapper.isActive()) {
                return false;
            }
            boolean valid;
            try {
                valid = conn != null && !conn.isClosed() && conn.isValid(1);
            } catch (SQLException probeError) {
                // 驱动探测抛错按失效处理，仍走条件摘除
                log.warn("会话连接有效性探测异常: key={}", key, probeError);
                valid = false;
            }
            // 探测窗口内查询可能恰好启动，必须复查，避免掐掉刚起跑的长查询
            if (wrapper.isActive()) {
                return false;
            }
            if (valid) {
                return false;
            }
            wrapper.markForRemoval();
            // 条件摘除：探测期间同键若已被并发重建，remove 失败，绝不盲删新 wrapper
            detached = sessionConnectionCache.remove(key, wrapper);
            if (detached) {
                log.info("清理失效的空闲会话连接: key={}, idleTime={}ms", key, idleTime);
            }
        }
        closeJdbcQuietly(conn);
        return detached;
    }
    // @AI-End F6xP8 20261016 Claude Code

    // @AI-Begin p3Lq9 20260929 Claude Code
    /**
     * 探测单个空闲 wrapper，失效则条件摘除并关闭。
     * 探测与摘除在同一 stripe 锁内完成，消除“isActive 检查 → isValid 探测”之间的 TOCTOU 窗口；
     * 物理关闭放到锁外执行，避免对端宕机时长时间占锁。
     *
     * @return 是否确实摘除并关闭了一个失效 wrapper
     */
    private boolean evictIdleIfInvalid(Long connectionId, ConnectionWrapper wrapper, long idleTime) {
        Connection conn = wrapper.connection;
        boolean detached;
        synchronized (lockFor(connectionId)) {
            // 锁内复查：等锁期间可能已有执行进入
            if (wrapper.isActive()) {
                return false;
            }
            boolean valid;
            try {
                valid = conn != null && !conn.isClosed() && conn.isValid(1);
            } catch (SQLException probeError) {
                // 驱动探测抛错按失效处理，仍走下面的条件摘除
                log.warn("连接有效性探测异常: connectionId={}", connectionId, probeError);
                valid = false;
            }
            // 探测窗口内查询可能恰好启动（执行线程已 enterUse），必须再复查一次，
            // 否则会把刚起跑的长查询连同 socket 一起掐掉
            if (wrapper.isActive()) {
                return false;
            }
            if (valid) {
                log.debug("连接仍然有效，保留: connectionId={}, idleTime={}ms", connectionId, idleTime);
                return false;
            }
            wrapper.markForRemoval();
            // 条件摘除：探测期间同 id 若已被并发重建，remove 失败，绝不盲删新 wrapper
            detached = connectionCache.remove(connectionId, wrapper);
            if (!detached) {
                log.info("探测期间连接已被并发重建，保留新 wrapper: connectionId={}", connectionId);
            } else {
                log.info("清理失效的空闲连接: connectionId={}, idleTime={}ms", connectionId, idleTime);
            }
        }
        // 旧物理连接无论摘除成功与否都已确认失效：锁外关闭，避免其成为孤儿
        closeJdbcQuietly(conn);
        return detached;
    }
    // @AI-End p3Lq9 20260929 Claude Code
    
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
        // @AI-Begin y6Hk3 20260929 Claude Code
        closeAllRedisResources();
        // @AI-End y6Hk3 20260929 Claude Code
        log.info("所有连接已关闭");
    }

    // @AI-Begin p4Qw7 20260929 Claude Code
    /** 停机时关闭全部 Redis 连接池与集群连接，释放 TCP 连接与周期驱逐任务。 */
    private void closeAllRedisResources() {
        for (JedisPool pool : redisPoolCache.values()) {
            closeQuietly(pool);
        }
        for (JedisCluster cluster : redisClusterCache.values()) {
            closeQuietly(cluster);
        }
        redisPoolCache.clear();
        redisClusterCache.clear();
    }
    // @AI-End p4Qw7 20260929 Claude Code
}

