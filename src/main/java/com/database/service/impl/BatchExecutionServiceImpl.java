package com.database.service.impl;

import com.database.common.PageResult;
import com.database.dto.batch.BatchExecutionRequest;
import com.database.dto.batch.BatchExecutionResponse;
import com.database.dto.batch.BatchExecutionRecordDTO;
import com.database.enums.DatabaseType;
import com.database.model.BatchExecutionRecord;
import com.database.model.ConnectionConfig;
import com.database.repository.BatchExecutionRecordRepository;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.BatchExecutionService;
import com.database.util.ConnectionManager;
import com.database.util.SqlScriptParser;
import com.database.util.SqlScriptParser.ParsedSqlStatement;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.sql.BatchUpdateException;
import java.sql.Statement;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import javax.annotation.PreDestroy;

/**
 * 批量执行服务实现
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class BatchExecutionServiceImpl implements BatchExecutionService {

    private static final long MAX_PARSE_FILE_SIZE = 5 * 1024 * 1024; // 5MB，超过此大小不解析SQL
    /** 上传响应中允许返回的最大内容长度，避免大文件在前后端重复驻留内存 */
    public static final long MAX_CONTENT_RETURN_SIZE = 512 * 1024; // 512KB
    /** 预估 SQL 条数超过此值时跳过预解析，改为执行时流式解析 */
    private static final int MAX_PREPARSE_SQL_ESTIMATE = 5000;
    /** 流式执行模式下内存中保留的最大执行结果条数（含失败项） */
    private static final int MAX_EXECUTION_RESULTS_IN_MEMORY = 500;
    /** 持久化到数据库的执行结果 JSON 最大字节数 */
    private static final int MAX_RESULTS_JSON_SIZE = 1024 * 1024;
    /** 结果列表中单条 SQL 文本最大保留长度 */
    private static final int MAX_SQL_PREVIEW_LENGTH = 500;

    private final ConnectionConfigRepository connectionRepository;
    private final ConnectionManager connectionManager;
    private final SqlScriptParser sqlScriptParser;
    private final BatchExecutionRecordRepository recordRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();
    
    // 存储上传的文件
    private final Map<String, ScriptFile> fileStorage = new ConcurrentHashMap<>();
    
    // 存储执行任务（运行时任务，完成后会保存到数据库）
    private final Map<String, ExecutionTask> taskStorage = new ConcurrentHashMap<>();
    
    // 存储分片上传信息
    private final Map<String, ChunkUploadInfo> chunkUploadStorage = new ConcurrentHashMap<>();
    
    // 存储解析进度信息（key: fileId或uploadId）
    private final Map<String, ParseProgressInfo> parseProgressStorage = new ConcurrentHashMap<>();
    
    // 线程池用于并行执行 - 增加线程数提高并发能力
    private final ExecutorService executorService = Executors.newFixedThreadPool(
            Math.max(8, Runtime.getRuntime().availableProcessors() * 2),
            r -> {
                Thread t = new Thread(r, "BatchExec-" + System.nanoTime() % 10000);
                t.setDaemon(true);
                return t;
            }
    );

    /**
     * SQL 并发执行专用线程池（复用线程，避免每次并发执行都创建/销毁线程池）
     *
     * - 预解析分区并发（executeItemsInParallel）
     * - 流式并发消费者（executeStreamingFileInParallel）
     */
    private final ExecutorService parallelSqlExecutor = Executors.newFixedThreadPool(
            Math.max(16, Runtime.getRuntime().availableProcessors() * 4),
            r -> {
                Thread t = new Thread(r, "BatchSQL-" + System.nanoTime() % 10000);
                t.setDaemon(true);
                return t;
            }
    );

    // 专用连接池 - 复用数据库连接，减少创建开销
    private final Map<Long, ConnectionPool> connectionPools = new ConcurrentHashMap<>();

    /**
     * 连接池类 - 管理单个数据源的连接复用
     */
    private class ConnectionPool {
        private final Long connectionId;
        private final DatabaseType dbType;
        private final ConnectionConfig config;
        private final Queue<Connection> pool = new ConcurrentLinkedQueue<>();
        private final Map<Connection, Statement> statementCache = new ConcurrentHashMap<>();
        private final AtomicLong lastBorrowTime = new AtomicLong(System.currentTimeMillis());
        private final int maxPoolSize; // 动态池大小
        private static final long MAX_IDLE_TIME_MS = 5 * 60 * 1000; // 5分钟空闲

        ConnectionPool(Long connectionId, DatabaseType dbType, ConnectionConfig config) {
            this.connectionId = connectionId;
            this.dbType = dbType;
            this.config = config;
            // 动态设置池大小：至少20个，最多50个
            this.maxPoolSize = Math.min(50, Math.max(20, Runtime.getRuntime().availableProcessors() * 4));
        }

        synchronized Connection borrowConnection(ConnectionManager connectionManager) throws SQLException {
            // 先尝试从池中获取可用连接
            Connection conn = pool.poll();
            while (conn != null) {
                try {
                    if (!conn.isClosed() && conn.isValid(5)) {
                        lastBorrowTime.set(System.currentTimeMillis());
                        return conn;
                    }
                } catch (SQLException e) {
                    // 连接无效，丢弃
                }
                conn = pool.poll();
            }

            // 池为空，创建新连接（不超过最大池大小）
            if (pool.size() < maxPoolSize) {
                com.database.dto.ConnectionDTO dto = convertToDTO(config);
                Connection newConn = connectionManager.getConnection(dto, dbType);
                lastBorrowTime.set(System.currentTimeMillis());
                return newConn;
            }

            // 池已满，等待并重试
            throw new SQLException("连接池已满");
        }

        void returnConnection(Connection conn) {
            if (conn == null) return;
            try {
                if (!conn.isClosed()) {
                    // 检查空闲时间，过长则关闭
                    if (System.currentTimeMillis() - lastBorrowTime.get() > MAX_IDLE_TIME_MS) {
                        closeStatement(conn);
                        conn.close();
                        return;
                    }
                    // 放回池中
                    if (pool.size() < maxPoolSize) {
                        pool.offer(conn);
                    } else {
                        closeStatement(conn);
                        conn.close();
                    }
                }
            } catch (SQLException e) {
                // 忽略关闭错误
            }
        }

        Statement getStatement(Connection conn) throws SQLException {
            return statementCache.computeIfAbsent(conn, c -> {
                try {
                    Statement stmt = c.createStatement();
                    stmt.setQueryTimeout(1800);
                    return stmt;
                } catch (SQLException e) {
                    throw new RuntimeException(e);
                }
            });
        }

        void closeStatement(Connection conn) {
            Statement stmt = statementCache.remove(conn);
            if (stmt != null) {
                try {
                    stmt.close();
                } catch (SQLException e) {
                    // 忽略
                }
            }
        }

        void closeAll() {
            Connection conn;
            while ((conn = pool.poll()) != null) {
                try {
                    closeStatement(conn);
                    conn.close();
                } catch (SQLException e) {
                    // 忽略
                }
            }
            statementCache.clear();
        }
    }

    /**
     * 从连接池获取Statement（复用）
     */
    private Statement getStatementFromPool(Long connectionId, Connection conn) throws SQLException {
        ConnectionPool pool = connectionPools.get(connectionId);
        if (pool != null) {
            return pool.getStatement(conn);
        }
        return conn.createStatement();
    }

    /**
     * 获取或创建连接池
     */
    private ConnectionPool getConnectionPool(Long connectionId, DatabaseType dbType, ConnectionConfig config) {
        return connectionPools.computeIfAbsent(connectionId,
            k -> new ConnectionPool(connectionId, dbType, config));
    }

    /**
     * 从连接池获取连接
     */
    private Connection getConnectionFromPool(Long connectionId, ConnectionConfig config, DatabaseType dbType) throws SQLException {
        ConnectionPool pool = getConnectionPool(connectionId, dbType, config);
        try {
            return pool.borrowConnection(connectionManager);
        } catch (SQLException e) {
            // 连接池获取失败，回退到直接创建连接
            log.warn("连接池获取失败，回退到直接创建连接: {}", e.getMessage());
            com.database.dto.ConnectionDTO dto = convertToDTO(config);
            return connectionManager.getConnection(dto, dbType);
        }
    }

    /**
     * 归还连接到连接池
     */
    private void returnConnectionToPool(Long connectionId, Connection conn, ConnectionConfig config, DatabaseType dbType) {
        ConnectionPool pool = connectionPools.get(connectionId);
        if (pool != null) {
            pool.returnConnection(conn);
        } else {
            // 没有连接池，直接关闭
            if (conn != null) {
                try {
                    conn.close();
                } catch (SQLException e) {
                    // 忽略
                }
            }
        }
    }

    // 线程池用于SQL解析（多线程解析大文件）
    // 增加线程数以提高并发解析能力（每个CPU核心2-3个线程）
    private final ExecutorService parseExecutor = Executors.newFixedThreadPool(
            Math.max(8, Runtime.getRuntime().availableProcessors() * 2),
            r -> new Thread(r, "SQLParse-" + r.hashCode())
    );

    // 线程池用于批量上传（并行处理多个文件）
    // 限制并发数，避免内存溢出（最多同时处理20个文件）
    private final ExecutorService uploadExecutor = Executors.newFixedThreadPool(
            Math.min(20, Runtime.getRuntime().availableProcessors() * 3),
            r -> new Thread(r, "FileUpload-" + r.hashCode())
    );
    
    /**
     * 获取上传线程池（供Controller使用）
     */
    public ExecutorService getUploadExecutor() {
        return uploadExecutor;
    }
    
    /**
     * 获取解析进度存储（供Controller使用）
     */
    public Map<String, ParseProgressInfo> getParseProgressStorage() {
        return parseProgressStorage;
    }
    
    /**
     * 上传SQL文件（不解析，仅存储内容，执行时再解析）
     */
    public String uploadScriptFileWithoutParsing(String fileName, String content) {
        String fileId = UUID.randomUUID().toString();
        fileStorage.put(fileId, new ScriptFile(fileId, fileName, content, null));
        log.info("上传SQL文件（跳过解析）: fileId={}, fileName={}, size={}", fileId, fileName, content.length());
        return fileId;
    }
    
    /**
     * 上传SQL文件（不解析，使用指定fileId）
     */
    public void uploadScriptFileWithoutParsing(String fileName, String content, String fileId) {
        fileStorage.put(fileId, new ScriptFile(fileId, fileName, content, null));
        log.info("上传SQL文件（跳过解析）: fileId={}, fileName={}, size={}", fileId, fileName, content.length());
    }

    /**
     * 是否应跳过上传阶段的 SQL 预解析（改为执行时流式解析）
     */
    private boolean shouldSkipPreParse(long fileSize, String content) {
        if (fileSize > MAX_PARSE_FILE_SIZE) {
            return true;
        }
        if (fileSize > 512 * 1024 && estimateSqlStatementCount(content) > MAX_PREPARSE_SQL_ESTIMATE) {
            return true;
        }
        return false;
    }

    /**
     * 快速估算 SQL 条数（分号计数，仅作启发式判断）
     */
    private int estimateSqlStatementCount(String content) {
        if (content == null || content.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (int i = 0; i < content.length(); i++) {
            if (content.charAt(i) == ';') {
                count++;
            }
        }
        return count;
    }

    /**
     * 获取文件内容预览（供前端查看，限制长度避免 OOM）
     */
    public String getFileContentPreview(String fileId, int maxLength) {
        ScriptFile file = fileStorage.get(fileId);
        if (file == null) {
            throw new RuntimeException("文件不存在: " + fileId);
        }
        String content = file.getContent();
        int limit = Math.max(1024, Math.min(maxLength, 256 * 1024));
        if (content.length() <= limit) {
            return content;
        }
        return content.substring(0, limit) + "\n\n-- ... 文件过大，仅显示前 " + limit + " 字符 ...";
    }

    /**
     * 流式/大批量执行时，仅保留有限数量的执行结果，避免内存膨胀
     */
    private void trackExecutionResult(ExecutionTask task, ScriptExecutionItem item) {
        if (!task.isStreamingMode()) {
            task.addExecutionItem(item);
            return;
        }
        boolean failed = item.getStatus() == ExecutionStatus.FAILED;
        if (failed || task.getExecutionItems().size() < MAX_EXECUTION_RESULTS_IN_MEMORY) {
            if (item.getSql() != null && item.getSql().length() > MAX_SQL_PREVIEW_LENGTH) {
                item.setSql(truncateSql(item.getSql()));
            }
            task.addExecutionItem(item);
        }
    }

    private String truncateSql(String sql) {
        if (sql == null || sql.length() <= MAX_SQL_PREVIEW_LENGTH) {
            return sql;
        }
        return sql.substring(0, MAX_SQL_PREVIEW_LENGTH) + "...";
    }

    private List<BatchExecutionResponse.ScriptExecutionResult> buildResultsForPersistence(
            ExecutionTask task) {
        List<BatchExecutionResponse.ScriptExecutionResult> results = new ArrayList<>();
        for (ScriptExecutionItem item : task.getExecutionItems()) {
            BatchExecutionResponse.ScriptExecutionResult result =
                new BatchExecutionResponse.ScriptExecutionResult();
            result.setFileId(item.getFileId());
            result.setFileName(item.getFileName());
            result.setScriptIndex(item.getScriptIndex());
            result.setSql(truncateSql(item.getSql()));
            result.setStatus(item.getStatus().name());
            result.setExecutionTime(item.getExecutionTime());
            result.setErrorMessage(item.getErrorMessage());
            result.setAffectedRows(item.getAffectedRows());
            result.setConnectionId(item.getConnectionId());
            results.add(result);
        }
        if (task.isStreamingMode() && task.getExecutedCount().get() > results.size()) {
            log.info("流式执行结果已截断: taskId={}, saved={}, totalExecuted={}",
                task.getTaskId(), results.size(), task.getExecutedCount().get());
        }
        return results;
    }
    
    /**
     * 上传SQL文件（使用指定的fileId，用于异步解析）
     */
    public String uploadScriptFile(String fileName, String content, String fileId) {
        ParseProgressInfo progressInfo = parseProgressStorage.get(fileId);
        if (progressInfo == null) {
            throw new RuntimeException("进度信息不存在: " + fileId);
        }
        
        try {
            // 在上传时解析SQL（使用多线程解析，带进度回调）
            long parseStartTime = System.currentTimeMillis();
            List<ParsedSqlStatement> parsedStatements = parseScriptWithMultiThread(content, progressInfo);
            long parseTime = System.currentTimeMillis() - parseStartTime;
            
            fileStorage.put(fileId, new ScriptFile(fileId, fileName, content, parsedStatements));
            progressInfo.setStatus(ParseProgressInfo.ParseStatus.COMPLETED);
            progressInfo.setProgress(100);
            progressInfo.setSqlCount(parsedStatements.size());
            progressInfo.setParseTime(parseTime);
            
            log.info("上传SQL文件: fileId={}, fileName={}, size={}, sqlCount={}, parseTime={}ms", 
                fileId, fileName, content.length(), parsedStatements.size(), parseTime);
            return fileId;
        } catch (Exception e) {
            progressInfo.setStatus(ParseProgressInfo.ParseStatus.FAILED);
            progressInfo.setErrorMessage(e.getMessage());
            log.error("解析SQL文件失败: fileId={}", fileId, e);
            throw e;
        } finally {
            // 解析完成后，延迟清理进度信息（给前端时间查询）
            CompletableFuture.runAsync(() -> {
                try {
                    Thread.sleep(60000); // 60秒后清理
                    parseProgressStorage.remove(fileId);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }
    }
    
    @Override
    public String uploadScriptFile(String fileName, String content) {
        String fileId = UUID.randomUUID().toString();
        long fileSize = content.length();
        
        // 检查文件大小或预估 SQL 条数，超过阈值不预解析
        if (shouldSkipPreParse(fileSize, content)) {
            log.info("跳过上传播预解析: fileName={}, fileSize={}, estimatedSql={}",
                fileName, fileSize, estimateSqlStatementCount(content));
            fileStorage.put(fileId, new ScriptFile(fileId, fileName, content, null));
            return fileId;
        }
        
        // 创建解析进度跟踪
        ParseProgressInfo progressInfo = new ParseProgressInfo(fileId, fileName, (long) content.length());
        parseProgressStorage.put(fileId, progressInfo);
        
        try {
            // 在上传时解析SQL（使用多线程解析，带进度回调）
            long parseStartTime = System.currentTimeMillis();
            List<ParsedSqlStatement> parsedStatements = parseScriptWithMultiThread(content, progressInfo);
            long parseTime = System.currentTimeMillis() - parseStartTime;
            
            fileStorage.put(fileId, new ScriptFile(fileId, fileName, content, parsedStatements));
            progressInfo.setStatus(ParseProgressInfo.ParseStatus.COMPLETED);
            progressInfo.setProgress(100);
            progressInfo.setSqlCount(parsedStatements.size());
            progressInfo.setParseTime(parseTime);
            
            log.info("上传SQL文件: fileId={}, fileName={}, size={}, sqlCount={}, parseTime={}ms", 
                fileId, fileName, content.length(), parsedStatements.size(), parseTime);
            return fileId;
        } catch (Exception e) {
            progressInfo.setStatus(ParseProgressInfo.ParseStatus.FAILED);
            progressInfo.setErrorMessage(e.getMessage());
            log.error("解析SQL文件失败: fileId={}", fileId, e);
            throw e;
        } finally {
            // 解析完成后，延迟清理进度信息（给前端时间查询）
            CompletableFuture.runAsync(() -> {
                try {
                    Thread.sleep(60000); // 60秒后清理
                    parseProgressStorage.remove(fileId);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }
    }
    
    @Override
    public String initChunkUpload(String fileName, Long fileSize, Integer chunkSize) {
        String uploadId = UUID.randomUUID().toString();
        ChunkUploadInfo info = new ChunkUploadInfo(uploadId, fileName, fileSize, chunkSize);
        chunkUploadStorage.put(uploadId, info);
        log.info("初始化分片上传: uploadId={}, fileName={}, fileSize={}, chunkSize={}", 
            uploadId, fileName, fileSize, chunkSize);
        return uploadId;
    }
    
    @Override
    public boolean uploadChunk(String uploadId, Integer chunkIndex, byte[] chunkData) {
        ChunkUploadInfo info = chunkUploadStorage.get(uploadId);
        if (info == null) {
            throw new RuntimeException("上传会话不存在: " + uploadId);
        }
        
        synchronized (info) {
            info.addChunk(chunkIndex, chunkData);
            log.debug("上传分片: uploadId={}, chunkIndex={}, chunkSize={}, totalChunks={}/{}", 
                uploadId, chunkIndex, chunkData.length, info.getReceivedChunks().size(), info.getTotalChunks());
        }
        
        return true;
    }

    @Override
    public String completeChunkUpload(String uploadId) {
        ChunkUploadInfo info = chunkUploadStorage.get(uploadId);
        if (info == null) {
            throw new RuntimeException("上传会话不存在: " + uploadId);
        }

        String fileId = UUID.randomUUID().toString();

        try {
            // 合并所有分片
            byte[] fileData = info.mergeChunks();
            String content = new String(fileData, StandardCharsets.UTF_8);

            // 检查文件大小，超过阈值不解析
            boolean shouldParse = !shouldSkipPreParse(info.getFileSize(), content);

            if (!shouldParse) {
                // 不解析：直接存储文件内容
                log.info("分片上传完成，跳过预解析: fileName={}, fileSize={}", info.getFileName(), info.getFileSize());

                fileStorage.put(fileId, new ScriptFile(fileId, info.getFileName(), content, null));

                // 创建解析进度信息（标记为已完成但未解析）
                ParseProgressInfo progressInfo = new ParseProgressInfo(fileId, info.getFileName(), (long) content.length());
                progressInfo.setStatus(ParseProgressInfo.ParseStatus.COMPLETED);
                progressInfo.setProgress(100);
                progressInfo.setSqlCount(null); // 未解析
                parseProgressStorage.put(uploadId, progressInfo);
                parseProgressStorage.put(fileId, progressInfo);

                // 清理分片数据
                chunkUploadStorage.remove(uploadId);

                log.info("完成分片上传(不解析): uploadId={}, fileId={}, fileName={}, size={}",
                    uploadId, fileId, info.getFileName(), content.length());

                return fileId;
            }

            // 创建解析进度跟踪（使用uploadId作为key，前端可以通过uploadId查询进度）
            ParseProgressInfo progressInfo = new ParseProgressInfo(fileId, info.getFileName(), (long) content.length());
            parseProgressStorage.put(uploadId, progressInfo); // 使用uploadId作为key
            parseProgressStorage.put(fileId, progressInfo); // 同时使用fileId作为key

            // 使用多线程解析SQL（带进度回调）
            long parseStartTime = System.currentTimeMillis();
            List<ParsedSqlStatement> parsedStatements = parseScriptWithMultiThread(content, progressInfo);
            long parseTime = System.currentTimeMillis() - parseStartTime;

            fileStorage.put(fileId, new ScriptFile(fileId, info.getFileName(), content, parsedStatements));
            progressInfo.setStatus(ParseProgressInfo.ParseStatus.COMPLETED);
            progressInfo.setProgress(100);
            progressInfo.setSqlCount(parsedStatements.size());
            progressInfo.setParseTime(parseTime);

            // 清理分片数据
            chunkUploadStorage.remove(uploadId);

            log.info("完成分片上传: uploadId={}, fileId={}, fileName={}, size={}, sqlCount={}, parseTime={}ms",
                uploadId, fileId, info.getFileName(), content.length(), parsedStatements.size(), parseTime);

            return fileId;
        } catch (Exception e) {
            ParseProgressInfo progressInfo = parseProgressStorage.get(uploadId);
            if (progressInfo != null) {
                progressInfo.setStatus(ParseProgressInfo.ParseStatus.FAILED);
                progressInfo.setErrorMessage(e.getMessage());
            }
            chunkUploadStorage.remove(uploadId);
            log.error("完成分片上传失败: uploadId={}", uploadId, e);
            throw new RuntimeException("完成分片上传失败: " + e.getMessage(), e);
        } finally {
            // 解析完成后，延迟清理进度信息
            final String finalUploadId = uploadId;
            final String finalFileId = fileId;
            CompletableFuture.runAsync(() -> {
                try {
                    Thread.sleep(60000); // 60秒后清理
                    parseProgressStorage.remove(finalUploadId);
                    parseProgressStorage.remove(finalFileId);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }
    }
    
    /**
     * 使用多线程解析SQL脚本（针对大文件优化）
     * 对于包含大量SQL的文件（如6000个SQL），优化解析策略
     */
    private List<ParsedSqlStatement> parseScriptWithMultiThread(String script) {
        return parseScriptWithMultiThread(script, null);
    }
    
    /**
     * 使用多线程解析SQL脚本（带进度回调）
     */
    private List<ParsedSqlStatement> parseScriptWithMultiThread(String script, ParseProgressInfo progressInfo) {
        if (script == null || script.trim().isEmpty()) {
            return new ArrayList<>();
        }
        
        // 初始化进度
        if (progressInfo != null) {
            progressInfo.setStatus(ParseProgressInfo.ParseStatus.PARSING);
            progressInfo.setProgress(0);
        }
        
        // 对于小文件，直接使用单线程解析（避免线程开销）
        // 调整阈值：对于小文件使用单线程，中等文件使用适度并行，大文件使用充分并行
        int fileSizeThreshold = 512 * 1024; // 512KB（降低阈值，更早启用多线程）
        if (script.length() < fileSizeThreshold) {
            if (progressInfo != null) {
                progressInfo.setProgress(20); // 开始解析
            }
            
            // 对于小文件，使用模拟进度更新（基于字符数）
            // 创建一个进度更新线程，模拟解析进度
            if (progressInfo != null && script.length() > 1000) {
                final int totalSize = script.length();
                final AtomicInteger processedSize = new AtomicInteger(0);
                
                // 启动进度模拟线程
                Thread progressThread = new Thread(() -> {
                    try {
                        int baseProgress = 20;
                        int maxProgress = 95;
                        int progressRange = maxProgress - baseProgress;
                        
                        while (processedSize.get() < totalSize) {
                            int current = processedSize.get();
                            int progress = baseProgress + (int) (current * progressRange / (double) totalSize);
                            progressInfo.setProgress(Math.min(progress, maxProgress));
                            
                            // 每处理10%更新一次
                            int targetSize = (int) (totalSize * 0.1);
                            int nextTarget = ((current / targetSize) + 1) * targetSize;
                            
                            if (nextTarget > totalSize) {
                                Thread.sleep(50); // 最后阶段，更频繁更新
                            } else {
                                Thread.sleep(100); // 每100ms检查一次
                            }
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
                progressThread.setDaemon(true);
                progressThread.start();
                
                // 解析完成后，更新进度
                List<ParsedSqlStatement> result = sqlScriptParser.parseScript(script);
                processedSize.set(totalSize);
                
                if (progressInfo != null) {
                    progressInfo.setProgress(100);
                    progressInfo.setSqlCount(result.size());
                }
                
                // 等待进度线程结束
                try {
                    progressThread.join(1000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                
                return result;
            } else {
                // 很小的文件，直接解析
                List<ParsedSqlStatement> result = sqlScriptParser.parseScript(script);
                if (progressInfo != null) {
                    progressInfo.setProgress(100);
                    progressInfo.setSqlCount(result.size());
                }
                return result;
            }
        }
        
        // 大文件：先按行分割，然后多线程并行解析
        log.debug("使用多线程解析文件: size={}", script.length());
        
        try {
            if (progressInfo != null) {
                progressInfo.setProgress(5); // 开始分割
            }
            
            // 动态调整段落大小：根据文件大小和SQL数量预估
            // 对于包含大量SQL的文件（如6000个SQL），使用更小的段落以提高并行度
            int segmentSize = fileSizeThreshold;
            if (script.length() > 5 * 1024 * 1024) { // 超过5MB的文件
                segmentSize = 256 * 1024; // 使用256KB的段落，增加并行度
            }
            
            // 将文件按行分割成多个段落
            List<String> segments = splitScriptIntoSegments(script, segmentSize);
            
            if (segments.size() == 1) {
                // 如果只有一段，直接解析
                if (progressInfo != null) {
                    progressInfo.setProgress(50);
                }
                List<ParsedSqlStatement> result = sqlScriptParser.parseScript(script);
                if (progressInfo != null) {
                    progressInfo.setProgress(100);
                    progressInfo.setSqlCount(result.size());
                }
                return result;
            }
            
            if (progressInfo != null) {
                progressInfo.setProgress(10); // 分割完成，开始解析
                progressInfo.setTotalSegments(segments.size());
            }
            
            // 使用并行流解析各个段落
            List<CompletableFuture<List<ParsedSqlStatement>>> futures = new ArrayList<>();
            final AtomicInteger completedSegments = new AtomicInteger(0);
            final long totalSize = script.length();
            final AtomicLong processedSize = new AtomicLong(0);
            
            // 启动进度更新线程（基于已处理的字符数）
            // 注意：这个线程只作为辅助，实际的进度更新主要在段落完成时进行
            Thread progressUpdateThread = null;
            if (progressInfo != null && segments.size() > 1) {
                progressUpdateThread = new Thread(() -> {
                    try {
                        int baseProgress = 10;
                        int maxProgress = 85;
                        int progressRange = maxProgress - baseProgress;
                        
                        while (processedSize.get() < totalSize) {
                            long current = processedSize.get();
                            // 只有当进度更新线程计算的进度大于当前进度时才更新
                            // 这样可以避免覆盖段落完成时更新的更准确的进度
                            int calculatedProgress = baseProgress + (int) (current * progressRange / (double) totalSize);
                            int currentProgress = progressInfo.getProgress();
                            
                            // 只有当计算的进度明显大于当前进度时才更新（避免频繁覆盖）
                            if (calculatedProgress > currentProgress + 2) {
                                progressInfo.setProgress(Math.min(calculatedProgress, maxProgress));
                            }
                            
                            // 每200ms更新一次进度（降低频率，避免与段落完成更新冲突）
                            Thread.sleep(200);
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
                progressUpdateThread.setDaemon(true);
                progressUpdateThread.start();
            }
            
            for (int i = 0; i < segments.size(); i++) {
                final int segmentIndex = i;
                final String segment = segments.get(i);
                final long segmentLength = segment.length();
                
                CompletableFuture<List<ParsedSqlStatement>> future = CompletableFuture.supplyAsync(() -> {
                    try {
                        List<ParsedSqlStatement> statements = sqlScriptParser.parseScript(segment);
                        
                        // 更新已处理的字符数
                        long processed = processedSize.addAndGet(segmentLength);
                        
                        // 更新进度（10% + 已完成的段落数 * 75% / 总段落数）
                        if (progressInfo != null) {
                            int completed = completedSegments.incrementAndGet();
                            // 基于段落完成数和字符数综合计算进度
                            double segmentProgress = completed * 75.0 / segments.size();
                            double charProgress = processed * 75.0 / totalSize;
                            // 取两者的平均值，使进度更平滑
                            int progress = 10 + (int) ((segmentProgress + charProgress) / 2.0);
                            // 确保进度不会倒退
                            int currentProgress = progressInfo.getProgress();
                            int newProgress = Math.max(currentProgress, Math.min(progress, 85));
                            progressInfo.setProgress(newProgress);
                            progressInfo.setCompletedSegments(completed);
                            
                            // 记录进度更新日志（用于调试）
                            if (completed == segments.size() || completed % Math.max(1, segments.size() / 10) == 0) {
                                log.debug("进度更新: 段落 {}/{}, 字符进度 {}/{}, 计算进度={}%, 实际进度={}%", 
                                    completed, segments.size(), processed, totalSize, progress, newProgress);
                            }
                        }
                        
                        if (segmentIndex % 10 == 0 || statements.size() > 100) {
                            log.debug("段落 {}/{} 解析完成: sqlCount={}, progress={}%", 
                                segmentIndex + 1, segments.size(), statements.size(),
                                progressInfo != null ? progressInfo.getProgress() : 0);
                        }
                        return statements;
                    } catch (Exception e) {
                        log.error("段落 {} 解析失败", segmentIndex, e);
                        // 即使失败也要更新进度
                        processedSize.addAndGet(segmentLength);
                        completedSegments.incrementAndGet();
                        return new ArrayList<>();
                    }
                }, parseExecutor);
                
                futures.add(future);
            }
            
            // 等待所有段落解析完成并合并结果
            List<ParsedSqlStatement> allStatements = Collections.synchronizedList(new ArrayList<>());
            int[] baseIndex = {0}; // 使用数组包装以支持lambda表达式
            
            // 并行收集结果，但按顺序分配索引
            CompletableFuture<Void> allFutures = CompletableFuture.allOf(
                futures.toArray(new CompletableFuture[0])
            );
            allFutures.get(); // 等待所有段落解析完成
            
            // 停止进度更新线程
            if (progressUpdateThread != null) {
                processedSize.set(totalSize); // 标记为完成
                try {
                    progressUpdateThread.join(500);
                } catch (Exception e) {
                    // 忽略
                }
            }
            
            if (progressInfo != null) {
                progressInfo.setProgress(85); // 开始合并结果
            }
            
            // 按顺序合并结果，确保索引连续
            int totalToMerge = futures.size();
            int mergedCount = 0;
            for (CompletableFuture<List<ParsedSqlStatement>> future : futures) {
                try {
                    List<ParsedSqlStatement> statements = future.get();
                    // 重新分配索引
                    for (ParsedSqlStatement stmt : statements) {
                        allStatements.add(new ParsedSqlStatement(baseIndex[0]++, stmt.getSql(), stmt.isBlockStatement()));
                    }
                    
                    // 更新合并进度（85% - 95%）
                    mergedCount++;
                    if (progressInfo != null) {
                        int mergeProgress = 85 + (int) (mergedCount * 10.0 / totalToMerge);
                        progressInfo.setProgress(Math.min(mergeProgress, 95));
                    }
                } catch (Exception e) {
                    log.error("获取段落解析结果失败", e);
                    mergedCount++;
                }
            }
            
            if (progressInfo != null) {
                progressInfo.setProgress(100);
                progressInfo.setSqlCount(allStatements.size());
            }
            
            log.info("多线程解析完成: totalSegments={}, totalSqlCount={}, fileSize={}KB", 
                segments.size(), allStatements.size(), script.length() / 1024);
            return allStatements;
            
        } catch (Exception e) {
            if (progressInfo != null) {
                progressInfo.setStatus(ParseProgressInfo.ParseStatus.FAILED);
                progressInfo.setErrorMessage(e.getMessage());
            }
            log.error("多线程解析失败，回退到单线程解析", e);
            // 失败时回退到单线程解析
            if (progressInfo != null) {
                progressInfo.setProgress(50);
            }
            List<ParsedSqlStatement> result = sqlScriptParser.parseScript(script);
            if (progressInfo != null) {
                progressInfo.setProgress(100);
                progressInfo.setSqlCount(result.size());
            }
            return result;
        }
    }
    
    /**
     * 将SQL脚本按大小分割成多个段落
     * 尽量在SQL语句边界处分割（避免破坏SQL语句）
     */
    private List<String> splitScriptIntoSegments(String script, int segmentSize) {
        List<String> segments = new ArrayList<>();
        int len = script.length();
        int currentPos = 0;
        
        while (currentPos < len) {
            int endPos = Math.min(currentPos + segmentSize, len);
            
            // 如果不是最后一个段落，尝试在SQL语句边界处分割
            if (endPos < len) {
                // 向后查找分号、/ 等SQL分隔符
                int searchStart = Math.max(currentPos, endPos - segmentSize / 4);
                int splitPos = findBestSplitPoint(script, searchStart, endPos);
                
                if (splitPos > currentPos) {
                    endPos = splitPos;
                }
            }
            
            segments.add(script.substring(currentPos, endPos));
            currentPos = endPos;
        }
        
        return segments;
    }
    
    /**
     * 查找最佳分割点（在SQL语句边界处）
     */
    private int findBestSplitPoint(String script, int start, int end) {
        // 查找最近的换行符、分号或 / 分隔符
        for (int i = end - 1; i >= start; i--) {
            char c = script.charAt(i);
            if (c == '\n' || c == ';') {
                return i + 1;
            }
            // Oracle的 / 分隔符（单独一行）
            if (c == '/' && i > 0 && script.charAt(i - 1) == '\n') {
                // 检查后面是否也是换行
                if (i + 1 < script.length() && (script.charAt(i + 1) == '\n' || script.charAt(i + 1) == '\r')) {
                    return i + 1;
                }
            }
        }
        return end;
    }
    
    /**
     * 分片上传信息
     */
    private static class ChunkUploadInfo {
        private final String uploadId;
        private final String fileName;
        private final Long fileSize;
        private final Integer chunkSize;
        private final Map<Integer, byte[]> chunks = new ConcurrentHashMap<>();
        private final Set<Integer> receivedChunks = ConcurrentHashMap.newKeySet();
        
        public ChunkUploadInfo(String uploadId, String fileName, Long fileSize, Integer chunkSize) {
            this.uploadId = uploadId;
            this.fileName = fileName;
            this.fileSize = fileSize;
            this.chunkSize = chunkSize;
        }
        
        public void addChunk(Integer chunkIndex, byte[] chunkData) {
            chunks.put(chunkIndex, chunkData);
            receivedChunks.add(chunkIndex);
        }
        
        public byte[] mergeChunks() {
            int totalChunks = (int) Math.ceil((double) fileSize / chunkSize);
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream(fileSize.intValue());
            
            for (int i = 0; i < totalChunks; i++) {
                byte[] chunk = chunks.get(i);
                if (chunk == null) {
                    throw new RuntimeException("缺少分片: " + i);
                }
                try {
                    outputStream.write(chunk);
                } catch (IOException e) {
                    throw new RuntimeException("合并分片失败", e);
                }
            }
            
            return outputStream.toByteArray();
        }
        
        public String getUploadId() { return uploadId; }
        public String getFileName() { return fileName; }
        public Long getFileSize() { return fileSize; }
        public Integer getChunkSize() { return chunkSize; }
        public Set<Integer> getReceivedChunks() { return receivedChunks; }
        public int getTotalChunks() { return (int) Math.ceil((double) fileSize / chunkSize); }
    }
    
    /**
     * 解析进度信息
     */
    public static class ParseProgressInfo {
        public enum ParseStatus {
            PARSING, COMPLETED, FAILED
        }
        
        private final String fileId;
        private final String fileName;
        private final Long fileSize;
        private ParseStatus status = ParseStatus.PARSING;
        private Integer progress = 0; // 0-100
        private Integer totalSegments = 0;
        private Integer completedSegments = 0;
        private Integer sqlCount = 0;
        private Long parseTime = null;
        private String errorMessage = null;
        private final long createTime = System.currentTimeMillis();
        
        public ParseProgressInfo(String fileId, String fileName, Long fileSize) {
            this.fileId = fileId;
            this.fileName = fileName;
            this.fileSize = fileSize;
        }
        
        public String getFileId() { return fileId; }
        public String getFileName() { return fileName; }
        public Long getFileSize() { return fileSize; }
        public ParseStatus getStatus() { return status; }
        public void setStatus(ParseStatus status) { this.status = status; }
        public Integer getProgress() { return progress; }
        public void setProgress(Integer progress) { this.progress = Math.min(100, Math.max(0, progress)); }
        public Integer getTotalSegments() { return totalSegments; }
        public void setTotalSegments(Integer totalSegments) { this.totalSegments = totalSegments; }
        public Integer getCompletedSegments() { return completedSegments; }
        public void setCompletedSegments(Integer completedSegments) { this.completedSegments = completedSegments; }
        public Integer getSqlCount() { return sqlCount; }
        public void setSqlCount(Integer sqlCount) { this.sqlCount = sqlCount; }
        public Long getParseTime() { return parseTime; }
        public void setParseTime(Long parseTime) { this.parseTime = parseTime; }
        public String getErrorMessage() { return errorMessage; }
        public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
        public long getCreateTime() { return createTime; }
    }
    
    /**
     * 获取解析进度信息
     */
    public ParseProgressInfo getParseProgress(String fileIdOrUploadId) {
        return parseProgressStorage.get(fileIdOrUploadId);
    }
    
    /**
     * 获取文件解析信息（用于前端显示）
     */
    public FileParseInfo getFileParseInfo(String fileId) {
        ScriptFile file = fileStorage.get(fileId);
        if (file == null) {
            throw new RuntimeException("文件不存在: " + fileId);
        }
        
        FileParseInfo info = new FileParseInfo();
        info.setFileId(file.getFileId());
        info.setFileName(file.getFileName());
        info.setFileSize((long) file.getContent().length());
        if (file.getContent().length() <= MAX_CONTENT_RETURN_SIZE) {
            info.setContent(file.getContent());
        }
        info.setSqlCount(file.getParsedStatements() != null ? file.getParsedStatements().size() : null);
        
        if (file.getParsedStatements() != null) {
            List<SqlStatementInfo> sqlInfos = new ArrayList<>();
            int maxShow = Math.min(100, file.getParsedStatements().size());
            for (int i = 0; i < maxShow; i++) {
                ParsedSqlStatement stmt = file.getParsedStatements().get(i);
                SqlStatementInfo sqlInfo = new SqlStatementInfo();
                sqlInfo.setIndex(stmt.getIndex());
                sqlInfo.setSql(truncateSql(stmt.getSql()));
                sqlInfo.setIsBlockStatement(stmt.isBlockStatement());
                sqlInfo.setSqlLength(stmt.getSql().length());
                sqlInfos.add(sqlInfo);
            }
            info.setSqlStatements(sqlInfos);
        }
        
        return info;
    }
    
    /**
     * 文件解析信息
     */
    public static class FileParseInfo {
        private String fileId;
        private String fileName;
        private Long fileSize;
        private Integer sqlCount;
        private String content;
        private List<SqlStatementInfo> sqlStatements;
        
        public String getFileId() { return fileId; }
        public void setFileId(String fileId) { this.fileId = fileId; }
        
        public String getFileName() { return fileName; }
        public void setFileName(String fileName) { this.fileName = fileName; }
        
        public Long getFileSize() { return fileSize; }
        public void setFileSize(Long fileSize) { this.fileSize = fileSize; }
        
        public Integer getSqlCount() { return sqlCount; }
        public void setSqlCount(Integer sqlCount) { this.sqlCount = sqlCount; }

        public String getContent() { return content; }
        public void setContent(String content) { this.content = content; }
        
        public List<SqlStatementInfo> getSqlStatements() { return sqlStatements; }
        public void setSqlStatements(List<SqlStatementInfo> sqlStatements) { this.sqlStatements = sqlStatements; }
    }
    
    /**
     * SQL语句信息
     */
    public static class SqlStatementInfo {
        private Integer index;
        private String sql;
        private Boolean isBlockStatement;
        private Integer sqlLength;
        
        public Integer getIndex() { return index; }
        public void setIndex(Integer index) { this.index = index; }
        
        public String getSql() { return sql; }
        public void setSql(String sql) { this.sql = sql; }
        
        public Boolean getIsBlockStatement() { return isBlockStatement; }
        public void setIsBlockStatement(Boolean isBlockStatement) { this.isBlockStatement = isBlockStatement; }
        
        public Integer getSqlLength() { return sqlLength; }
        public void setSqlLength(Integer sqlLength) { this.sqlLength = sqlLength; }
    }
    
    @Override
    public String startBatchExecution(BatchExecutionRequest request) {
        String taskId = UUID.randomUUID().toString();
        
        List<ScriptExecutionItem> executionItems = Collections.synchronizedList(new ArrayList<>());
        Set<Long> uniqueConnectionIds = new LinkedHashSet<>();
        List<StreamingFileWork> streamingWorks = new ArrayList<>();
        
        for (BatchExecutionRequest.ScriptFileInfo fileInfo : request.getScriptFiles()) {
            ScriptFile file = fileStorage.get(fileInfo.getFileId());
            if (file == null) {
                throw new RuntimeException("文件不存在: " + fileInfo.getFileId());
            }
            
            List<ParsedSqlStatement> statements = file.getParsedStatements();
            
            if (fileInfo.getContent() != null && !fileInfo.getContent().isEmpty()
                    && !fileInfo.getContent().equals(file.getContent())) {
                log.info("检测到文件内容已修改，重新解析: fileId={}", fileInfo.getFileId());
                String editedContent = fileInfo.getContent();
                statements = shouldSkipPreParse(editedContent.length(), editedContent)
                    ? null
                    : sqlScriptParser.parseScript(editedContent);
                fileStorage.put(fileInfo.getFileId(),
                    new ScriptFile(fileInfo.getFileId(), fileInfo.getFileName(), editedContent, statements));
            } else if (statements != null) {
                // 已有解析结果，使用
            } else {
                // 未解析的文件：边解析边执行模式
                log.info("文件未预解析，将边解析边执行: fileId={}", fileInfo.getFileId());
                statements = null;
            }
            
            List<Long> targetConnectionIds = resolveConnectionIds(fileInfo);
            if (targetConnectionIds.isEmpty()) {
                throw new RuntimeException("文件未分配数据源: " + fileInfo.getFileName());
            }
            uniqueConnectionIds.addAll(targetConnectionIds);
            int order = fileInfo.getOrder() != null ? fileInfo.getOrder() : 0;

            if (statements != null) {
                for (Long connectionId : targetConnectionIds) {
                    for (int i = 0; i < statements.size(); i++) {
                        ParsedSqlStatement statement = statements.get(i);
                        ScriptExecutionItem item = new ScriptExecutionItem();
                        item.setFileId(fileInfo.getFileId());
                        item.setFileName(fileInfo.getFileName());
                        item.setScriptIndex(i);
                        item.setSql(statement.getSql());
                        item.setConnectionId(connectionId);
                        item.setOrder(order);
                        item.setIsBlockStatement(statement.isBlockStatement());
                        executionItems.add(item);
                    }
                }
            } else {
                for (Long connectionId : targetConnectionIds) {
                    streamingWorks.add(new StreamingFileWork(connectionId, fileInfo.getFileId(),
                        fileInfo.getFileName(), order));
                }
            }
        }
        
        executionItems.sort(Comparator
            .comparing(ScriptExecutionItem::getOrder)
            .thenComparing(ScriptExecutionItem::getFileId)
            .thenComparing(ScriptExecutionItem::getConnectionId)
            .thenComparing(ScriptExecutionItem::getScriptIndex));
        
        List<Long> taskConnectionIds = request.getConnectionIds();
        if (taskConnectionIds == null || taskConnectionIds.isEmpty()) {
            taskConnectionIds = new ArrayList<>(uniqueConnectionIds);
        }
        ExecutionTask task = new ExecutionTask(taskId, executionItems, taskConnectionIds);
        task.setStreamingWorks(streamingWorks);
        task.setStreamingMode(!streamingWorks.isEmpty());
        task.setContinueOnError(Boolean.TRUE.equals(request.getContinueOnError()));
        task.setThreadCount(request.getThreadCount() != null ? request.getThreadCount() : 1);
        launchExecutionTask(task);
        
        log.info("开始批量执行: taskId={}, 预解析项={}, 流式(边解析边执行)数={}", 
            taskId, executionItems.size(), streamingWorks.size());
        return taskId;
    }

    /** 启动执行任务：写入 RUNNING 记录后立即异步执行 */
    private void launchExecutionTask(ExecutionTask task) {
        task.setStatus(ExecutionStatus.RUNNING);
        taskStorage.put(task.getTaskId(), task);
        saveExecutionRecord(task);
        executorService.submit(() -> executeTask(task));
    }
    
    @Override
    public BatchExecutionResponse getExecutionProgress(String taskId) {
        ExecutionTask task = taskStorage.get(taskId);
        if (task != null) {
            return task.toResponse();
        }
        // 内存任务已结束或被清理时，从数据库读取最新进度
        return recordRepository.findByTaskId(taskId)
            .map(this::buildProgressFromRecord)
            .orElseThrow(() -> new RuntimeException("任务不存在: " + taskId));
    }

    private BatchExecutionResponse buildProgressFromRecord(BatchExecutionRecord record) {
        BatchExecutionResponse response = new BatchExecutionResponse();
        response.setTaskId(record.getTaskId());
        response.setStatus(record.getStatus());
        response.setTotalScripts(record.getTotalScripts() != null ? record.getTotalScripts() : 0);
        response.setExecutedScripts(record.getExecutedScripts() != null ? record.getExecutedScripts() : 0);
        response.setSuccessScripts(record.getSuccessScripts() != null ? record.getSuccessScripts() : 0);
        response.setFailedScripts(record.getFailedScripts() != null ? record.getFailedScripts() : 0);
        response.setProgress(record.getProgress() != null ? record.getProgress() : 0);
        response.setErrorMessage(record.getErrorMessage());
        response.setResults(Collections.emptyList());
        return response;
    }

    /** 节流更新数据库中的执行进度（供列表轮询展示已执行数量） */
    private void notifyExecutionProgress(ExecutionTask task) {
        if (task.getStatus() != ExecutionStatus.RUNNING) {
            return;
        }
        int executed = task.getExecutedCount().get();
        if (executed <= 0) {
            return;
        }
        long now = System.currentTimeMillis();
        long last = task.getLastProgressSaveMs().get();
        if (executed % 10 != 0 && now - last < 2000) {
            return;
        }
        task.getLastProgressSaveMs().set(now);
        updateExecutionProgressSnapshot(task);
    }

    private void updateExecutionProgressSnapshot(ExecutionTask task) {
        try {
            recordRepository.findByTaskId(task.getTaskId()).ifPresent(record -> {
                record.setStatus(ExecutionStatus.RUNNING.name());
                int totalScripts = task.getExecutionItems().size();
                if (totalScripts == 0 && !task.getStreamingWorks().isEmpty()) {
                    totalScripts = Math.max(task.getExecutedCount().get(), 1);
                }
                record.setTotalScripts(totalScripts);
                record.setExecutedScripts(task.getExecutedCount().get());
                record.setSuccessScripts(task.getSuccessCount().get());
                record.setFailedScripts(task.getFailedCount().get());
                if (totalScripts > 0) {
                    record.setProgress((int) (record.getExecutedScripts() * 100.0 / totalScripts));
                }
                recordRepository.save(record);
            });
        } catch (Exception e) {
            log.warn("更新执行进度快照失败: taskId={}", task.getTaskId(), e);
        }
    }
    
    @Override
    public void cancelExecution(String taskId) {
        ExecutionTask task = taskStorage.get(taskId);
        if (task != null) {
            task.cancel();
            log.info("取消执行任务: taskId={}", taskId);
        }
    }
    
    @Override
    public String retryExecution(String taskId, List<ScriptUpdate> scriptUpdates) {
        ExecutionTask originalTask = taskStorage.get(taskId);
        if (originalTask == null) {
            throw new RuntimeException("原任务不存在: " + taskId);
        }
        
        // 应用SQL更新
        Map<String, Map<Integer, String>> updatesMap = new HashMap<>();
        for (ScriptUpdate update : scriptUpdates) {
            updatesMap.computeIfAbsent(update.getFileId(), k -> new HashMap<>())
                .put(update.getScriptIndex(), update.getNewSql());
        }
        
        // 创建新的执行任务，从失败点开始
        List<ScriptExecutionItem> newItems = new ArrayList<>();
        boolean startFromFailure = false;
        
        for (ScriptExecutionItem item : originalTask.getExecutionItems()) {
            // 如果已经成功，跳过
            if (item.getStatus() == ExecutionStatus.SUCCESS) {
                continue;
            }
            
            // 从第一个失败、未执行或已执行被回滚的项开始
            if (item.getStatus() == ExecutionStatus.FAILED || 
                item.getStatus() == ExecutionStatus.PENDING ||
                item.getStatus() == ExecutionStatus.EXECUTED_ROLLED_BACK) {
                startFromFailure = true;
            }
            
            if (startFromFailure) {
                ScriptExecutionItem newItem = item.clone();
                
                // 应用SQL更新
                Map<Integer, String> fileUpdates = updatesMap.get(item.getFileId());
                if (fileUpdates != null && fileUpdates.containsKey(item.getScriptIndex())) {
                    newItem.setSql(fileUpdates.get(item.getScriptIndex()));
                }
                
                newItem.setStatus(ExecutionStatus.PENDING);
                newItems.add(newItem);
            }
        }
        
        // 创建新任务
        String newTaskId = UUID.randomUUID().toString();
        ExecutionTask newTask = new ExecutionTask(newTaskId, newItems, originalTask.getConnectionIds());
        launchExecutionTask(newTask);
        
        log.info("重新执行任务: originalTaskId={}, newTaskId={}, remainingScripts={}", 
            taskId, newTaskId, newItems.size());
        return newTaskId;
    }

    @Override
    public String retryFromRecord(String taskId, boolean onlyFailed) {
        // 从数据库获取历史记录
        BatchExecutionRecord record = recordRepository.findByTaskId(taskId)
            .orElseThrow(() -> new RuntimeException("执行记录不存在: " + taskId));

        // 解析执行结果
        List<BatchExecutionResponse.ScriptExecutionResult> results;
        try {
            results = objectMapper.readValue(record.getResults(),
                new TypeReference<List<BatchExecutionResponse.ScriptExecutionResult>>() {});
        } catch (Exception e) {
            throw new RuntimeException("解析执行结果失败: " + e.getMessage());
        }

        // 过滤需要重试的项目
        List<ScriptExecutionItem> itemsToRetry = new ArrayList<>();

        for (BatchExecutionResponse.ScriptExecutionResult result : results) {
            boolean shouldRetry;

            if (onlyFailed) {
                // 只重试失败的任务
                shouldRetry = "FAILED".equals(result.getStatus());
            } else {
                // 重试所有未成功执行的任务（包括失败、未执行等）
                shouldRetry = !"SUCCESS".equals(result.getStatus());
            }

            if (shouldRetry) {
                // 获取原始SQL内容
                String sql = result.getSql();
                if (sql == null || sql.isEmpty()) {
                    // 尝试从fileStorage重新解析获取
                    try {
                        FileParseInfo parseInfo = getFileParseInfo(result.getFileId());
                        if (parseInfo != null && parseInfo.getSqlStatements() != null
                            && result.getScriptIndex() < parseInfo.getSqlStatements().size()) {
                            sql = parseInfo.getSqlStatements().get(result.getScriptIndex()).getSql();
                        }
                    } catch (Exception e) {
                        log.warn("获取SQL内容失败: fileId={}, index={}, error={}",
                            result.getFileId(), result.getScriptIndex(), e.getMessage());
                    }
                }

                if (sql != null && !sql.isEmpty()) {
                    ScriptExecutionItem item = new ScriptExecutionItem();
                    item.setFileId(result.getFileId());
                    item.setFileName(result.getFileName());
                    item.setScriptIndex(result.getScriptIndex());
                    item.setSql(sql);
                    item.setConnectionId(result.getConnectionId());
                    item.setStatus(ExecutionStatus.PENDING);
                    itemsToRetry.add(item);
                }
            }
        }

        if (itemsToRetry.isEmpty()) {
            throw new RuntimeException("没有需要重试的任务");
        }

        // 获取连接ID列表
        Set<Long> connectionIdSet = itemsToRetry.stream()
            .map(ScriptExecutionItem::getConnectionId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        List<Long> connectionIds = new ArrayList<>(connectionIdSet);

        // 创建新任务
        String newTaskId = UUID.randomUUID().toString();
        ExecutionTask newTask = new ExecutionTask(newTaskId, itemsToRetry, connectionIds);
        launchExecutionTask(newTask);

        log.info("从历史记录重新执行: originalTaskId={}, newTaskId={}, retryCount={}, onlyFailed={}",
            taskId, newTaskId, itemsToRetry.size(), onlyFailed);
        return newTaskId;
    }

    @Override
    public List<String> batchRetryFromRecords(List<String> taskIds) {
        List<String> newTaskIds = new ArrayList<>();
        List<String> errors = new ArrayList<>();

        for (String taskId : taskIds) {
            try {
                String newTaskId = retryFromRecord(taskId, true);
                newTaskIds.add(newTaskId);
            } catch (Exception e) {
                errors.add(taskId + ": " + e.getMessage());
                log.warn("重试任务失败: taskId={}, error={}", taskId, e.getMessage());
            }
        }

        if (newTaskIds.isEmpty() && !errors.isEmpty()) {
            throw new RuntimeException("批量重试失败: " + String.join("; ", errors));
        }

        log.info("批量重试完成: 总数={}, 成功={}, 失败={}", taskIds.size(), newTaskIds.size(), errors.size());
        return newTaskIds;
    }
    
    @Override
    public List<String> getAllTaskIds() {
        return new ArrayList<>(taskStorage.keySet());
    }
    
    /**
     * 查询执行记录（分页）
     */
    public PageResult<BatchExecutionRecordDTO> queryRecords(Integer current, Integer size, 
                                                              String status, String keyword) {
        Pageable pageable = PageRequest.of(current - 1, size);
        Page<BatchExecutionRecord> page;
        
        if (status != null && !status.isEmpty()) {
            page = recordRepository.searchByStatus(status, keyword, pageable);
        } else if (keyword != null && !keyword.isEmpty()) {
            page = recordRepository.search(keyword, pageable);
        } else {
            page = recordRepository.findAllByOrderByCreateTimeDesc(pageable);
        }
        
        List<BatchExecutionRecordDTO> dtos = page.getContent().stream()
            .map(this::convertToDTO)
            .collect(Collectors.toList());
        
        return new PageResult<>(dtos, page.getTotalElements(), current, size);
    }
    
    /**
     * 根据任务ID获取执行记录
     */
    public BatchExecutionRecordDTO getRecordByTaskId(String taskId) {
        BatchExecutionRecord record = recordRepository.findByTaskId(taskId)
            .orElseThrow(() -> new RuntimeException("执行记录不存在: " + taskId));
        return convertToDTO(record);
    }
    
    /**
     * 删除执行记录
     */
    @Transactional
    public void deleteRecord(Long id) {
        if (id == null || !recordRepository.existsById(id)) {
            log.warn("删除执行记录失败，记录不存在: id={}", id);
            return;
        }
        recordRepository.deleteById(id);
        log.info("删除执行记录: id={}", id);
    }
    
    /**
     * 批量删除执行记录
     */
    @Transactional
    public void deleteRecords(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        // 使用批量删除，避免对不存在的 id 抛出 EmptyResultDataAccessException 导致整体回滚
        recordRepository.deleteAllByIdInBatch(ids);
        log.info("批量删除执行记录: count={}", ids.size());
    }
    
    /**
     * 清除所有执行记录
     */
    @Transactional
    public void clearAllRecords() {
        recordRepository.deleteAll();
        log.info("清除所有执行记录");
    }
    
    /**
     * 转换为DTO
     */
    private BatchExecutionRecordDTO convertToDTO(BatchExecutionRecord record) {
        BatchExecutionRecordDTO dto = new BatchExecutionRecordDTO();
        dto.setId(record.getId());
        dto.setTaskId(record.getTaskId());
        dto.setStatus(record.getStatus());
        dto.setTotalScripts(record.getTotalScripts());
        dto.setExecutedScripts(record.getExecutedScripts());
        dto.setSuccessScripts(record.getSuccessScripts());
        dto.setFailedScripts(record.getFailedScripts());
        dto.setProgress(record.getProgress());
        dto.setErrorMessage(record.getErrorMessage());
        dto.setCreateTime(record.getCreateTime());
        dto.setCompleteTime(record.getCompleteTime());

        // 解析connectionIds
        if (record.getConnectionIds() != null && !record.getConnectionIds().isEmpty()) {
            try {
                List<Long> connectionIds = objectMapper.readValue(record.getConnectionIds(),
                    new TypeReference<List<Long>>() {});
                dto.setConnectionIds(connectionIds);
            } catch (Exception e) {
                log.warn("解析connectionIds失败: taskId=" + record.getTaskId(), e);
            }
        }
        
        // 解析执行结果详情
        if (record.getResults() != null && !record.getResults().isEmpty()) {
            try {
                List<BatchExecutionResponse.ScriptExecutionResult> results = 
                    objectMapper.readValue(record.getResults(), 
                        new TypeReference<List<BatchExecutionResponse.ScriptExecutionResult>>() {});
                dto.setResults(results);
            } catch (Exception e) {
                log.warn("解析执行结果失败: taskId=" + record.getTaskId(), e);
            }
        }
        
        return dto;
    }
    
    private List<Long> resolveConnectionIds(BatchExecutionRequest.ScriptFileInfo fileInfo) {
        if (fileInfo == null) {
            return Collections.emptyList();
        }
        
        List<Long> ids = new ArrayList<>();
        if (fileInfo.getConnectionIds() != null) {
            ids.addAll(fileInfo.getConnectionIds().stream()
                .filter(Objects::nonNull)
                .collect(Collectors.toList()));
        }
        
        if (ids.isEmpty() && fileInfo.getConnectionId() != null) {
            ids.add(fileInfo.getConnectionId());
        }
        
        return ids;
    }
    
    /**
     * 执行任务
     */
    private void executeTask(ExecutionTask task) {
        task.setStatus(ExecutionStatus.RUNNING);
        
        int threadCount = task.getThreadCount();
        
        Map<Long, List<ScriptExecutionItem>> itemsByConnection = task.getExecutionItems().stream()
            .collect(Collectors.groupingBy(
                ScriptExecutionItem::getConnectionId,
                LinkedHashMap::new,
                Collectors.toList()
            ));
        
        Map<Long, List<StreamingFileWork>> streamingByConnection = task.getStreamingWorks().stream()
            .collect(Collectors.groupingBy(StreamingFileWork::getConnectionId, LinkedHashMap::new, Collectors.toList()));
        
        for (Long cid : task.getConnectionIds()) {
            itemsByConnection.putIfAbsent(cid, new ArrayList<>());
            streamingByConnection.putIfAbsent(cid, new ArrayList<>());
        }
        
        List<CompletableFuture<Void>> futures = new ArrayList<>();
        
        for (Long connectionId : task.getConnectionIds()) {
            List<ScriptExecutionItem> items = itemsByConnection.getOrDefault(connectionId, new ArrayList<>());
            items.sort(Comparator
                .comparing(ScriptExecutionItem::getOrder)
                .thenComparing(ScriptExecutionItem::getFileId)
                .thenComparing(ScriptExecutionItem::getScriptIndex));
            List<StreamingFileWork> streamWorks = streamingByConnection.getOrDefault(connectionId, new ArrayList<>());
            
            CompletableFuture<Void> future;
            
        // 如果threadCount > 1，则使用并发执行
        // 并发模式：预解析模式直接分区执行，流式模式将流式文件分配到不同线程
        log.info("执行任务: taskId={}, threadCount={}, items.size={}, streamWorks.size={}",
            task.getTaskId(), threadCount, items.size(), streamWorks.size());

        if (threadCount > 1 && (!items.isEmpty() || !streamWorks.isEmpty())) {
                // 并发执行模式
                final int tc = threadCount;
                future = CompletableFuture.runAsync(() -> {
                    executeItemsInParallel(task, connectionId, items, streamWorks, tc);
                }, executorService);
            } else {
                // 顺序执行模式（默认或单线程）
                future = CompletableFuture.runAsync(() -> {
                    executeItemsForConnection(task, connectionId, items, streamWorks);
                }, executorService);
            }
            
            futures.add(future);
        }
        
        // 等待所有数据源执行完成
        try {
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
            
            if (task.isCancelled()) {
                task.setStatus(ExecutionStatus.CANCELLED);
            } else if (task.getFailedCount().get() > 0) {
                task.setStatus(ExecutionStatus.FAILED);
            } else {
                task.setStatus(ExecutionStatus.COMPLETED);
            }
        } catch (Exception e) {
            log.error("执行任务失败", e);
            task.setStatus(ExecutionStatus.FAILED);
            task.setErrorMessage(e.getMessage());
        } finally {
            // 保存执行记录到数据库
            saveExecutionRecord(task);
        }
    }
    
    /**
     * 并发执行SQL项（多线程）
     * 注意：并发执行下每个分区/消费者使用独立连接；连接统一从专用连接池借用并归还，以减少创建开销
     */
    private void executeItemsInParallel(ExecutionTask task, Long connectionId,
                                        List<ScriptExecutionItem> items,
                                        List<StreamingFileWork> streamWorks,
                                        int threadCount) {
        log.info("开始并发执行: taskId={}, connectionId={}, items={}, streamWorks={}, threadCount={}",
            task.getTaskId(), connectionId, items.size(), streamWorks.size(), threadCount);

        // 检查任务是否已被取消
        if (task.isCancelled()) {
            log.warn("任务在并发执行开始前已被取消: taskId={}", task.getTaskId());
            return;
        }

        ConnectionConfig config = connectionRepository.findById(connectionId)
            .orElseThrow(() -> new RuntimeException("连接配置不存在: " + connectionId));
        
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        
        try {
            List<CompletableFuture<Void>> partitionFutures = new ArrayList<>();

            log.debug("并发执行准备完成，开始分区: taskId={}, connectionId={}", task.getTaskId(), connectionId);

            // 1. 处理预解析的SQL项 - 分区并发执行
            if (!items.isEmpty()) {
                // 将SQL项分成threadCount组
                List<List<ScriptExecutionItem>> partitions = new ArrayList<>();
                int partitionSize = Math.max(1, items.size() / threadCount);
                for (int i = 0; i < items.size(); i += partitionSize) {
                    partitions.add(items.subList(i, Math.min(i + partitionSize, items.size())));
                }
                
                for (List<ScriptExecutionItem> partition : partitions) {
                    final List<ScriptExecutionItem> partitionItems = partition;
                    final Long connId = connectionId;
                    CompletableFuture<Void> pf = CompletableFuture.runAsync(() -> {
                        // 使用连接池获取连接
                        Connection conn = null;
                        try {
                            conn = getNewConnection(connId, config, dbType);
                            conn.setAutoCommit(false);

                            for (ScriptExecutionItem item : partitionItems) {
                                if (task.isCancelled()) break;
                                executeScriptItem(task, conn, item, dbType, config);
                            }
                            if (conn != null && !conn.isClosed()) conn.commit();
                        } catch (Exception e) {
                            try { if (conn != null && !conn.isClosed()) conn.rollback(); } catch (SQLException ignored) {}
                            log.error("分区并发执行失败: taskId={}, partitionSize={}, continueOnError={}",
                                task.getTaskId(), partitionItems.size(), task.getContinueOnError(), e);
                            for (ScriptExecutionItem item : partitionItems) {
                                if (item.getStatus() == ExecutionStatus.PENDING) {
                                    item.setStatus(ExecutionStatus.FAILED);
                                    item.setErrorMessage(e.getMessage());
                                    task.getFailedCount().incrementAndGet();
                                }
                            }
                        } finally {
                            // 归还连接到连接池
                            returnNewConnection(connId, conn, config, dbType);
                        }
                    }, parallelSqlExecutor);
                    partitionFutures.add(pf);
                }
            }

            // 2. 处理流式执行的文件 - 并发执行
            if (!streamWorks.isEmpty()) {
                for (StreamingFileWork work : streamWorks) {
                    final StreamingFileWork streamingWork = work;
                    CompletableFuture<Void> pf = CompletableFuture.runAsync(() -> {
                        // 流式并发：1个解析线程 + N个消费者并行执行（每个消费者独立连接）
                        // 注意：并发执行会改变“严格顺序执行”的语义；默认每条SQL独立提交，以最大化吞吐并降低锁持有时间。
                        try {
                            executeStreamingFileInParallel(task, streamingWork, config, dbType, threadCount);
                        } catch (Exception e) {
                            log.error("流式并发执行失败: connectionId={}, file={}", connectionId, streamingWork.getFileName(), e);
                        }
                    }, parallelSqlExecutor);
                    partitionFutures.add(pf);
                }
            }
            
            // 等待所有分区完成
            CompletableFuture.allOf(partitionFutures.toArray(new CompletableFuture[0])).join();
            
        } catch (Exception e) {
            log.error("并发执行失败: connectionId={}", connectionId, e);
        }
    }
    
    /**
     * 获取新连接（使用连接池）
     * 用于并发执行，复用连接减少创建开销
     */
    private Connection getNewConnection(Long connectionId, ConnectionConfig config, DatabaseType dbType) throws SQLException {
        return getConnectionFromPool(connectionId, config, dbType);
    }

    /**
     * 归还连接到连接池
     */
    private void returnNewConnection(Long connectionId, Connection conn, ConnectionConfig config, DatabaseType dbType) {
        returnConnectionToPool(connectionId, conn, config, dbType);
    }
    
    /**
     * 保存执行记录到数据库
     */
    private void saveExecutionRecord(ExecutionTask task) {
        try {
            BatchExecutionRecord record = recordRepository.findByTaskId(task.getTaskId())
                .orElseGet(BatchExecutionRecord::new);
            record.setTaskId(task.getTaskId());
            record.setStatus(task.getStatus().name());
            
            // 总脚本数：预解析的executionItems + 流式执行标记
            int totalScripts = task.getExecutionItems().size();
            if (totalScripts == 0 && !task.getStreamingWorks().isEmpty()) {
                // 流式执行模式：使用已执行数作为总数
                totalScripts = Math.max(task.getExecutedCount().get(), 1);
            }
            record.setTotalScripts(totalScripts);
            record.setExecutedScripts(task.getExecutedCount().get());
            record.setSuccessScripts(task.getSuccessCount().get());
            record.setFailedScripts(task.getFailedCount().get());
            
            // 计算进度
            if (record.getTotalScripts() > 0) {
                record.setProgress((int) (record.getExecutedScripts() * 100.0 / record.getTotalScripts()));
            } else {
                record.setProgress(0);
            }
            
            record.setErrorMessage(task.getErrorMessage());

            // 保存执行结果详情（JSON格式，大任务截断）
            try {
                List<BatchExecutionResponse.ScriptExecutionResult> results =
                    buildResultsForPersistence(task);
                String resultsJson = objectMapper.writeValueAsString(results);
                if (resultsJson.length() > MAX_RESULTS_JSON_SIZE) {
                    log.warn("执行结果 JSON 过大，仅保留失败项: taskId={}, size={}",
                        task.getTaskId(), resultsJson.length());
                    List<BatchExecutionResponse.ScriptExecutionResult> failedOnly = results.stream()
                        .filter(r -> "FAILED".equals(r.getStatus()))
                        .collect(Collectors.toList());
                    resultsJson = objectMapper.writeValueAsString(failedOnly);
                }
                record.setResults(resultsJson);
            } catch (Exception e) {
                log.warn("序列化执行结果失败", e);
            }

            // 保存连接ID列表（JSON格式）
            try {
                if (task.getConnectionIds() != null && !task.getConnectionIds().isEmpty()) {
                    String connectionIdsJson = objectMapper.writeValueAsString(task.getConnectionIds());
                    record.setConnectionIds(connectionIdsJson);
                }
            } catch (Exception e) {
                log.warn("序列化connectionIds失败", e);
            }
            
            // 如果任务已完成，设置完成时间
            if (task.getStatus() == ExecutionStatus.COMPLETED || 
                task.getStatus() == ExecutionStatus.FAILED || 
                task.getStatus() == ExecutionStatus.CANCELLED) {
                record.setCompleteTime(LocalDateTime.now());
            }
            
            recordRepository.save(record);
            log.info("保存执行记录: taskId={}, status={}", task.getTaskId(), record.getStatus());
        } catch (Exception e) {
            log.error("保存执行记录失败: taskId=" + task.getTaskId(), e);
        }
    }
    
    /** 流式文件工作项（边解析边执行，仅引用 fileId，内容从 fileStorage 读取） */
    static class StreamingFileWork {
        final Long connectionId;
        final String fileId;
        final String fileName;
        final int order;
        
        StreamingFileWork(Long connectionId, String fileId, String fileName, int order) {
            this.connectionId = connectionId;
            this.fileId = fileId;
            this.fileName = fileName;
            this.order = order;
        }
        
        Long getConnectionId() { return connectionId; }
        String getFileId() { return fileId; }
        String getFileName() { return fileName; }
        int getOrder() { return order; }
    }

    private String resolveStreamingContent(StreamingFileWork work) {
        ScriptFile file = fileStorage.get(work.getFileId());
        if (file == null) {
            throw new RuntimeException("文件不存在: " + work.getFileId());
        }
        return file.getContent();
    }
    
    /**
     * 为特定数据源执行脚本列表（含流式文件：边解析边执行）
     */
    private void executeItemsForConnection(ExecutionTask task, Long connectionId,
                                          List<ScriptExecutionItem> items,
                                          List<StreamingFileWork> streamingWorks) {
        ConnectionConfig config = connectionRepository.findById(connectionId)
            .orElseThrow(() -> new RuntimeException("连接配置不存在: " + connectionId));

        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());

        Connection conn = null;
        try {
            // 使用连接池获取连接
            conn = getConnectionFromPool(connectionId, config, dbType);

            // 关闭自动提交，使用事务
            boolean originalAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);

            try {
                // 合并预解析与流式工作，按 (order, fileId) 排序以保证文件顺序
                List<Object> workUnits = new ArrayList<>();
                Map<String, List<ScriptExecutionItem>> itemsByFile = items.stream()
                    .collect(Collectors.groupingBy(ScriptExecutionItem::getFileId, LinkedHashMap::new, Collectors.toList()));
                for (Map.Entry<String, List<ScriptExecutionItem>> e : itemsByFile.entrySet()) {
                    List<ScriptExecutionItem> fl = e.getValue();
                    if (!fl.isEmpty()) {
                        int ord = fl.get(0).getOrder();
                        workUnits.add(new Object[] { ord, e.getKey(), "pre", fl });
                    }
                }
                for (StreamingFileWork w : streamingWorks) {
                    workUnits.add(new Object[] { w.getOrder(), w.getFileId(), "stream", w });
                }
                workUnits.sort(Comparator
                    .<Object>comparingInt(x -> (Integer) ((Object[]) x)[0])
                    .thenComparing(x -> (String) ((Object[]) x)[1]));

                for (Object unit : workUnits) {
                    Object[] arr = (Object[]) unit;
                    if (task.isCancelled()) break;
                    try {
                        if (conn == null || conn.isClosed() || !conn.isValid(5)) {
                            // 归还旧连接
                            if (conn != null) {
                                returnConnectionToPool(connectionId, conn, config, dbType);
                            }
                            // 获取新连接
                            conn = getConnectionFromPool(connectionId, config, dbType);
                            conn.setAutoCommit(false);
                        }
                    } catch (SQLException e) {
                        log.error("重新获取连接失败: connectionId={}", connectionId, e);
                        throw new RuntimeException("连接失效: " + e.getMessage(), e);
                    }
                    try {
                        if ("pre".equals(arr[2])) {
                            List<ScriptExecutionItem> fileItems = (List<ScriptExecutionItem>) arr[3];
                            fileItems.sort(Comparator.comparing(ScriptExecutionItem::getScriptIndex));
                            runPreParsedFile(task, conn, fileItems, config, dbType);
                        } else {
                            executeStreamingFile(task, conn, (StreamingFileWork) arr[3], config, dbType);
                        }
                        if (conn != null && !conn.isClosed()) conn.commit();
                    } catch (Exception e) {
                        try { if (conn != null && !conn.isClosed()) conn.rollback(); } catch (SQLException ex) {}
                        if ("pre".equals(arr[2])) {
                            List<ScriptExecutionItem> fileItems = (List<ScriptExecutionItem>) arr[3];
                            for (ScriptExecutionItem item : fileItems) {
                                if (item.getStatus() == ExecutionStatus.SUCCESS) {
                                    if (!isDdlStatement(item.getSqlType()) && !isDmlStatement(item.getSqlType())) {
                                        item.setStatus(ExecutionStatus.EXECUTED_ROLLED_BACK);
                                        task.getSuccessCount().decrementAndGet();
                                        task.getFailedCount().incrementAndGet();
                                    }
                                } else if (item.getStatus() == ExecutionStatus.PENDING) {
                                    item.setStatus(ExecutionStatus.FAILED);
                                    item.setErrorMessage(e.getMessage());
                                    task.getFailedCount().incrementAndGet();
                                }
                            }
                        }
                        if (e.getMessage() != null && e.getMessage().contains("关闭的连接")) conn = null;
                        if (!task.getContinueOnError()) throw e;
                    }
                }
            } catch (Exception e) {
                log.error("执行脚本失败: connectionId={}", connectionId, e);
                throw e;
            } finally {
                // 恢复自动提交设置
                if (conn != null && !conn.isClosed()) {
                    try {
                        conn.setAutoCommit(originalAutoCommit);
                    } catch (SQLException e) {
                        log.warn("恢复自动提交设置失败", e);
                    }
                }
            }
            
        } catch (Exception e) {
            log.error("执行数据源脚本失败: connectionId={}", connectionId, e);

            // 标记未执行的脚本为失败
            for (ScriptExecutionItem item : items) {
                if (item.getStatus() == ExecutionStatus.PENDING ||
                    item.getStatus() == ExecutionStatus.RUNNING) {
                    item.setStatus(ExecutionStatus.FAILED);
                    // 如果已经有错误信息（在executeScriptItem中设置），保持原样
                    // 如果没有错误信息，说明是连接或事务级别的错误
                    if (item.getErrorMessage() == null || item.getErrorMessage().isEmpty()) {
                        item.setErrorMessage("连接或事务错误: " + e.getMessage());
                    }
                    task.getFailedCount().incrementAndGet();
                }
            }
        } finally {
            // 归还连接到连接池
            returnConnectionToPool(connectionId, conn, config, dbType);
        }
    }
    
    /**
     * 识别SQL类型
     */
    private String detectSqlType(String sql) {
        if (sql == null || sql.trim().isEmpty()) {
            return "UNKNOWN";
        }
        String upperSql = sql.trim().toUpperCase();
        // 移除可能的注释和空白
        String firstWord = upperSql.split("\\s+")[0];
        
        if (firstWord.startsWith("SELECT")) {
            return "SELECT";
        } else if (firstWord.startsWith("INSERT")) {
            return "INSERT";
        } else if (firstWord.startsWith("UPDATE")) {
            return "UPDATE";
        } else if (firstWord.startsWith("DELETE")) {
            return "DELETE";
        } else if (firstWord.startsWith("CREATE")) {
            return "CREATE";
        } else if (firstWord.startsWith("DROP")) {
            return "DROP";
        } else if (firstWord.startsWith("ALTER")) {
            return "ALTER";
        } else if (firstWord.startsWith("TRUNCATE")) {
            return "TRUNCATE";
        } else {
            return "OTHER";
        }
    }
    
    /**
     * 判断是否为DDL语句
     */
    private boolean isDdlStatement(String sqlType) {
        if (sqlType == null) {
            return false;
        }
        String upperType = sqlType.toUpperCase();
        return upperType.equals("CREATE") || 
               upperType.equals("ALTER") || 
               upperType.equals("DROP") || 
               upperType.equals("TRUNCATE");
    }
    
    /**
     * 判断是否为DML语句
     */
    private boolean isDmlStatement(String sqlType) {
        if (sqlType == null) {
            return false;
        }
        String upperType = sqlType.toUpperCase();
        return upperType.equals("INSERT") || 
               upperType.equals("UPDATE") || 
               upperType.equals("DELETE");
    }
    
    private void runPreParsedFile(ExecutionTask task, Connection conn,
            List<ScriptExecutionItem> fileItems, ConnectionConfig config, DatabaseType dbType) throws Exception {
        if (task.isCancelled()) {
            throw new InterruptedException("任务已取消");
        }

        // 如果是顺序执行模式（单线程），启用批量执行以提高性能
        // 批量执行可以显著减少网络往返次数，提升整体吞吐量
        // 适用场景：大量 DML/DDL 语句（INSERT/UPDATE/DELETE/CREATE 等）
        if (task.getThreadCount() <= 1) {
            // 单线程模式：使用批量执行
            executeScriptItemsBatch(task, conn, fileItems, dbType, config);
        } else {
            // 多线程模式：各线程已分区，使用普通逐条执行
            for (ScriptExecutionItem item : fileItems) {
                if (task.isCancelled()) {
                    throw new InterruptedException("任务已取消");
                }
                executeScriptItem(task, conn, item, dbType, config);
            }
        }
    }
    
    /**
     * 边解析边执行：每解析出一条SQL立即执行，不预加载全部
     * 优化：使用批量缓冲执行，减少网络往返次数
     */
    private void executeStreamingFile(ExecutionTask task, Connection conn, StreamingFileWork work,
            ConnectionConfig config, DatabaseType dbType) throws Exception {
        // 批量缓冲大小：增加到500条，减少提交次数
        final int BATCH_BUFFER_SIZE = 500;

        List<ScriptExecutionItem> buffer = new ArrayList<>(BATCH_BUFFER_SIZE);
        final String scriptContent = resolveStreamingContent(work);

        // 使用 forEachStatement 解析 SQL，同时收集到缓冲区
        sqlScriptParser.forEachStatement(scriptContent, stmt -> {
            if (task.isCancelled()) throw new RuntimeException("任务已取消");

            ScriptExecutionItem item = new ScriptExecutionItem();
            item.setFileId(work.getFileId());
            item.setFileName(work.getFileName());
            item.setScriptIndex(stmt.getIndex());
            item.setSql(stmt.getSql());
            item.setConnectionId(work.getConnectionId());
            item.setOrder(work.getOrder());
            item.setIsBlockStatement(stmt.isBlockStatement());
            buffer.add(item);

            // 缓冲区满时批量执行
            if (buffer.size() >= BATCH_BUFFER_SIZE) {
                flushBuffer(task, conn, buffer, dbType, config, work);
                buffer.clear();
            }
        });

        // 执行剩余缓冲区中的 SQL
        if (!buffer.isEmpty()) {
            flushBuffer(task, conn, buffer, dbType, config, work);
            buffer.clear();
        }
    }

    /**
     * 刷新缓冲区：批量执行缓冲区中的 SQL
     */
    private void flushBuffer(ExecutionTask task, Connection conn, List<ScriptExecutionItem> buffer,
                             DatabaseType dbType, ConnectionConfig config, StreamingFileWork work) {
        if (buffer.isEmpty()) {
            return;
        }

        try {
            // 使用批量执行
            executeScriptItemsBatch(task, conn, buffer, dbType, config);
            for (ScriptExecutionItem item : buffer) {
                trackExecutionResult(task, item);
            }
        } catch (Exception e) {
            // 批量执行失败，回退到逐条执行并按 continueOnError 策略处理
            log.warn("批量执行失败，回退到逐条执行: {}", e.getMessage());
            for (ScriptExecutionItem item : buffer) {
                if (task.isCancelled()) break;
                try {
                    executeScriptItemSingle(task, conn, item, dbType, config);
                    trackExecutionResult(task, item);
                } catch (Exception ex) {
                    task.getExecutedCount().incrementAndGet();
                    task.getFailedCount().incrementAndGet();
                    item.setStatus(ExecutionStatus.FAILED);
                    item.setErrorMessage(ex.getMessage());
                    trackExecutionResult(task, item);
                    if (!task.getContinueOnError()) {
                        throw new RuntimeException(ex);
                    }
                }
            }
        }
    }

    /**
     * 流式解析 + 多消费者并行执行。
     *
     * 模型：
     * - 生产者：解析线程，持续从脚本文本中解析出 SQL，放入队列
     * - 消费者：N 个执行线程，各自持有独立连接，从队列取 SQL 执行
     *
     * 语义与约束：
     * - 并发执行将不保证 SQL 的严格顺序；若脚本存在强顺序依赖（如先建表后插入），请使用顺序模式或预解析分区模式。
     * - 默认使用 autoCommit=true，让每条 SQL 独立提交（提升吞吐、减少锁/事务持有时间）。
     * - 出错时按 continueOnError 决定是否取消任务。
     */
    private void executeStreamingFileInParallel(ExecutionTask task,
                                               StreamingFileWork work,
                                               ConnectionConfig config,
                                               DatabaseType dbType,
                                               int threadCount) throws Exception {
        log.info("开始流式并发执行: taskId={}, connectionId={}, fileName={}, workers={}",
            task.getTaskId(), work.getConnectionId(), work.getFileName(), threadCount);

        final int workers = Math.max(1, threadCount);
        // 有界队列防止解析过快导致内存膨胀；容量可按需要调整
        final int queueCapacity = 1000;
        final BlockingQueue<ParsedSqlStatement> queue = new LinkedBlockingQueue<>(queueCapacity);
        final ParsedSqlStatement POISON = new ParsedSqlStatement(-1, "__POISON__", false);
        final AtomicInteger producerIndex = new AtomicInteger(0);
        final String scriptContent = resolveStreamingContent(work);

        // 生产者只负责解析，放到解析线程池，避免占用执行线程
        CompletableFuture<Void> producer = CompletableFuture.runAsync(() -> {
            try {
                sqlScriptParser.forEachStatement(scriptContent, stmt -> {
                    if (task.isCancelled()) {
                        throw new RuntimeException("任务已取消");
                    }
                    // 重新分配一个连续索引，避免后续展示中出现跨文件/跨线程的乱序索引冲突
                    ParsedSqlStatement toPut = new ParsedSqlStatement(
                        producerIndex.getAndIncrement(),
                        stmt.getSql(),
                        stmt.isBlockStatement()
                    );
                    try {
                        // 队列满时阻塞，形成自然背压
                        queue.put(toPut);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException(e);
                    }
                });
            } finally {
                // 通知所有消费者退出
                for (int i = 0; i < workers; i++) {
                    try {
                        queue.put(POISON);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }, parseExecutor);

        List<CompletableFuture<Void>> consumers = new ArrayList<>();
        final Long connId = work.getConnectionId();
        for (int i = 0; i < workers; i++) {
            CompletableFuture<Void> c = CompletableFuture.runAsync(() -> {
                Connection conn = null;
                try {
                    conn = getNewConnection(connId, config, dbType);
                    // 每条 SQL 独立提交，避免并发下的大事务与锁竞争
                    try { conn.setAutoCommit(true); } catch (SQLException ignored) { }

                    while (!task.isCancelled()) {
                        ParsedSqlStatement stmt;
                        try {
                            stmt = queue.take();
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                        if (stmt == POISON || stmt.getIndex() == -1) {
                            break;
                        }

                        ScriptExecutionItem item = new ScriptExecutionItem();
                        item.setFileId(work.getFileId());
                        item.setFileName(work.getFileName());
                        item.setScriptIndex(stmt.getIndex());
                        item.setSql(stmt.getSql());
                        item.setConnectionId(work.getConnectionId());
                        item.setOrder(work.getOrder());
                        item.setIsBlockStatement(stmt.isBlockStatement());

                        try {
                            executeScriptItem(task, conn, item, dbType, config);
                            trackExecutionResult(task, item);
                        } catch (Exception e) {
                            // executeScriptItem 仅在成功时递增 executed/success；失败需要在这里递增计数
                            task.getExecutedCount().incrementAndGet();
                            task.getFailedCount().incrementAndGet();
                            item.setStatus(ExecutionStatus.FAILED);
                            item.setErrorMessage(e.getMessage());
                            trackExecutionResult(task, item);
                            if (!task.getContinueOnError()) {
                                task.cancel();
                                break;
                            }
                        }
                    }
                } catch (Exception e) {
                    log.error("流式并发消费者异常: connectionId={}, file={}, continueOnError={}",
                        work.getConnectionId(), work.getFileName(), task.getContinueOnError(), e);
                    if (!task.getContinueOnError()) {
                        log.warn("流式并发发生异常且continueOnError=false，任务将被取消: taskId={}", task.getTaskId());
                        task.cancel();
                    }
                } finally {
                    // 归还连接到专用连接池，减少连接创建开销
                    returnNewConnection(connId, conn, config, dbType);
                }
            }, parallelSqlExecutor);
            consumers.add(c);
        }

        // 先等生产者完成（确保 poison pills 已投递），再等所有消费者退出
        producer.join();
        CompletableFuture.allOf(consumers.toArray(new CompletableFuture[0])).join();
    }

    @PreDestroy
    public void shutdownExecutorsAndPools() {
        try {
            executorService.shutdown();
        } catch (Exception ignored) { }
        try {
            parallelSqlExecutor.shutdown();
        } catch (Exception ignored) { }
        try {
            parseExecutor.shutdown();
        } catch (Exception ignored) { }
        try {
            uploadExecutor.shutdown();
        } catch (Exception ignored) { }

        // 关闭并清理专用连接池
        for (ConnectionPool pool : connectionPools.values()) {
            try {
                pool.closeAll();
            } catch (Exception ignored) { }
        }
        connectionPools.clear();
    }
    
    /**
     * 批量执行多个脚本项（使用 JDBC addBatch + executeBatch）
     * 适用于大量 DML/DDL 语句，能显著减少网络往返次数
     *
     * 注意：
     * - 不适用于 SELECT 查询（需要处理结果集）
     * - 不适用于 PL/SQL 块
     * - 每条 SQL 独立统计执行结果
     */
    private void executeScriptItemsBatch(ExecutionTask task, Connection conn,
                                          List<ScriptExecutionItem> items,
                                          DatabaseType dbType, ConnectionConfig config) throws Exception {
        if (items == null || items.isEmpty()) {
            return;
        }

        long batchStartTime = System.currentTimeMillis();

        Statement stmt = getStatementFromPool(items.get(0).getConnectionId(), conn);
        try {
            // 预处理：过滤出可以批量执行的 SQL
            List<ScriptExecutionItem> batchableItems = new ArrayList<>();
            List<ScriptExecutionItem> nonBatchableItems = new ArrayList<>();

            for (ScriptExecutionItem item : items) {
                if (task.isCancelled()) {
                    break;
                }

                String sqlType = detectSqlType(item.getSql());
                item.setSqlType(sqlType);

                boolean isSelect = "SELECT".equalsIgnoreCase(sqlType);
                boolean isPlSqlBlock = item.getIsBlockStatement() != null && item.getIsBlockStatement();

                if (isSelect || isPlSqlBlock) {
                    nonBatchableItems.add(item);
                } else {
                    batchableItems.add(item);
                }
            }

            // 1. 先执行非批量项（SELECT、PL/SQL 块等）
            for (ScriptExecutionItem item : nonBatchableItems) {
                if (task.isCancelled()) {
                    break;
                }
                try {
                    executeScriptItemSingle(task, conn, item, dbType, config);
                } catch (Exception e) {
                    // 非批量项执行失败，记录错误
                    task.getExecutedCount().incrementAndGet();
                    task.getFailedCount().incrementAndGet();
                    if (!task.getContinueOnError()) {
                        throw e;
                    }
                }
            }

            // 2. 批量执行可批量执行的 SQL
            if (!batchableItems.isEmpty()) {
                log.info("开始批量执行: total={}, batchSize={}", items.size(), batchableItems.size());

                List<int[]> updateCounts = new ArrayList<>();
                int successCount = 0;
                int failCount = 0;

                for (ScriptExecutionItem item : batchableItems) {
                    if (task.isCancelled()) {
                        break;
                    }

                    try {
                        // 替换动态参数
                        String sql = replaceDynamicParams(item.getSql(), config);
                        sql = sql.trim();

                        // 移除末尾分隔符
                        if (sql.endsWith("/")) {
                            sql = sql.substring(0, sql.length() - 1).trim();
                        } else if (sql.endsWith(";")) {
                            sql = sql.substring(0, sql.length() - 1).trim();
                        }

                        if (!sql.isEmpty()) {
                            stmt.addBatch(sql);
                        }

                        item.setStatus(ExecutionStatus.RUNNING);
                    } catch (Exception e) {
                        item.setStatus(ExecutionStatus.FAILED);
                        item.setErrorMessage(e.getMessage());
                        task.getExecutedCount().incrementAndGet();
                        task.getFailedCount().incrementAndGet();
                        failCount++;

                        if (!task.getContinueOnError()) {
                            throw e;
                        }
                    }
                }

                // 执行批量
                try {
                    int[] counts = stmt.executeBatch();
                    updateCounts.add(counts);

                    // 统计成功/失败
                    for (int i = 0; i < batchableItems.size(); i++) {
                        ScriptExecutionItem item = batchableItems.get(i);
                        if (item.getStatus() == ExecutionStatus.RUNNING) {
                            // 检查对应的 update count
                            int idx = i;
                            int count = (counts != null && idx < counts.length) ? counts[idx] : -1;

                            item.setStatus(ExecutionStatus.SUCCESS);
                            item.setAffectedRows(count);
                            item.setErrorMessage(null);
                            successCount++;
                            task.getExecutedCount().incrementAndGet();
                            task.getSuccessCount().incrementAndGet();
                        }
                    }

                    log.info("批量执行完成: success={}, failed={}, time={}ms",
                        successCount, failCount, System.currentTimeMillis() - batchStartTime);

                } catch (BatchUpdateException e) {
                    // 批量执行部分失败
                    int[] counts = e.getUpdateCounts();
                    log.error("批量执行部分失败: {}", e.getMessage());

                    for (int i = 0; i < batchableItems.size(); i++) {
                        ScriptExecutionItem item = batchableItems.get(i);
                        if (item.getStatus() == ExecutionStatus.RUNNING) {
                            if (counts != null && i < counts.length && counts[i] >= 0) {
                                item.setStatus(ExecutionStatus.SUCCESS);
                                item.setAffectedRows(counts[i]);
                                successCount++;
                                task.getExecutedCount().incrementAndGet();
                                task.getSuccessCount().incrementAndGet();
                            } else {
                                item.setStatus(ExecutionStatus.FAILED);
                                item.setErrorMessage("批量执行失败: " + e.getMessage());
                                failCount++;
                                task.getExecutedCount().incrementAndGet();
                                task.getFailedCount().incrementAndGet();
                            }
                        }
                    }

                    if (!task.getContinueOnError() && failCount > 0) {
                        throw e;
                    }
                }

                // 清除批量状态
                stmt.clearBatch();
            }

            notifyExecutionProgress(task);

        } catch (Exception e) {
            log.error("批量执行失败: {}", e.getMessage(), e);
            throw e;
        }
    }

    /**
     * 执行单个脚本项（原有逻辑）
     */
    private void executeScriptItem(ExecutionTask task, Connection conn,
                                   ScriptExecutionItem item, DatabaseType dbType,
                                   ConnectionConfig config) throws Exception {
        if (task.isCancelled()) {
            throw new InterruptedException("任务已取消");
        }

        // 识别并记录SQL类型
        String sqlType = detectSqlType(item.getSql());
        item.setSqlType(sqlType);

        executeScriptItemSingle(task, conn, item, dbType, config);
    }

    /**
     * 执行单个脚本项的核心逻辑
     */
    private void executeScriptItemSingle(ExecutionTask task, Connection conn,
                                          ScriptExecutionItem item, DatabaseType dbType,
                                          ConnectionConfig config) throws Exception {
        item.setStatus(ExecutionStatus.RUNNING);
        long startTime = System.currentTimeMillis();

        Statement stmt = getStatementFromPool(item.getConnectionId(), conn);
        try {
            // 判断是否为PL/SQL块
            boolean isPlSqlBlock = item.getIsBlockStatement() != null && item.getIsBlockStatement();

            // 替换SQL中的动态参数
            String sql = replaceDynamicParams(item.getSql(), config);
            sql = sql.trim();

            // 对于Oracle PL/SQL块，使用executeUpdate执行
            if (isPlSqlBlock && dbType == DatabaseType.ORACLE) {
                String upperSql = sql.toUpperCase().trim();
                if (upperSql.endsWith("END") && !sql.trim().endsWith(";")) {
                    sql = sql.trim() + ";";
                }
                log.debug("执行Oracle PL/SQL块: sql长度={}", sql.length());
                int updateCount = stmt.executeUpdate(sql);
                item.setAffectedRows(updateCount);
            } else {
                // 普通SQL语句：移除末尾的分隔符
                if (sql.endsWith("/")) {
                    sql = sql.substring(0, sql.length() - 1).trim();
                } else if (sql.endsWith(";")) {
                    sql = sql.substring(0, sql.length() - 1).trim();
                }
                // 使用execute执行普通SQL
                boolean hasResult = stmt.execute(sql);

                // 获取影响行数
                if (!hasResult) {
                    int updateCount = stmt.getUpdateCount();
                    item.setAffectedRows(updateCount);
                }
            }

            long executionTime = System.currentTimeMillis() - startTime;
            item.setExecutionTime(executionTime);

            // SQL执行成功，立即标记为成功
            item.setStatus(ExecutionStatus.SUCCESS);
            item.setErrorMessage(null);
            task.getExecutedCount().incrementAndGet();
            task.getSuccessCount().incrementAndGet();
            notifyExecutionProgress(task);

        } catch (SQLTimeoutException e) {
            long executionTime = System.currentTimeMillis() - startTime;
            item.setExecutionTime(executionTime);
            String errorMsg = String.format("SQL执行超时（已执行 %d 秒）: %s", executionTime / 1000, e.getMessage());
            item.setErrorMessage(errorMsg);
            item.setStatus(ExecutionStatus.FAILED);
            log.error("执行SQL超时: connectionId={}, fileName={}, sql长度={}, executionTime={}ms, error={}",
                config.getId(), item.getFileName(),
                item.getSql() != null ? item.getSql().length() : 0,
                executionTime, e.getMessage());
            throw new RuntimeException(errorMsg, e);
        } catch (Exception e) {
            long executionTime = System.currentTimeMillis() - startTime;
            item.setExecutionTime(executionTime);
            item.setErrorMessage(e.getMessage());
            item.setStatus(ExecutionStatus.FAILED);
            log.error("执行SQL失败: connectionId={}, fileName={}, sql长度={}, executionTime={}ms, error={}",
                config.getId(), item.getFileName(),
                item.getSql() != null ? item.getSql().length() : 0,
                executionTime, e.getMessage());
            throw e;
        }
    }
    
    /**
     * 替换SQL中的动态参数占位符
     * 支持 ${参数名} 格式的占位符
     * 例如：SELECT * FROM ${tableName} WHERE id = ${id}
     * 会被替换为：SELECT * FROM users WHERE id = 123
     */
    private String replaceDynamicParams(String sql, ConnectionConfig config) {
        if (sql == null || sql.isEmpty()) {
            return sql;
        }
        
        // 如果没有配置动态参数，直接返回原SQL
        if (config.getDynamicParams() == null || config.getDynamicParams().trim().isEmpty()) {
            return sql;
        }
        
        try {
            // 解析JSON字符串为Map
            Map<String, String> params = objectMapper.readValue(
                config.getDynamicParams(),
                new TypeReference<Map<String, String>>() {}
            );
            
            if (params == null || params.isEmpty()) {
                return sql;
            }
            
            // 替换 ${参数名} 格式的占位符
            String result = sql;
            int replaceCount = 0;
            for (Map.Entry<String, String> entry : params.entrySet()) {
                String paramName = entry.getKey();
                String paramValue = entry.getValue();
                
                if (paramName == null || paramName.trim().isEmpty()) {
                    continue; // 跳过空的参数名
                }
                
                // 使用正则表达式替换 ${paramName}，使用Pattern.quote确保特殊字符被正确转义
                // 这样可以支持参数名包含特殊字符（如 $, {, } 等）
                String pattern = "\\$\\{" + java.util.regex.Pattern.quote(paramName.trim()) + "\\}";
                String beforeReplace = result;
                result = result.replaceAll(pattern, paramValue != null ? paramValue : "");
                
                // 统计替换次数
                if (!beforeReplace.equals(result)) {
                    replaceCount++;
                    log.debug("参数替换: ${} -> {}, 连接ID={}", paramName, 
                        paramValue != null ? paramValue : "(空)", config.getId());
                }
            }
            
            if (replaceCount > 0) {
                log.debug("参数替换完成: 连接ID={}, 替换参数数量={}, 原始SQL长度={}, 替换后SQL长度={}", 
                    config.getId(), replaceCount, sql.length(), result.length());
            }
            
            return result;
        } catch (Exception e) {
            log.warn("替换动态参数失败，使用原始SQL: connectionId={}, error={}", 
                config.getId(), e.getMessage(), e);
            return sql;
        }
    }
    
    private com.database.dto.ConnectionDTO convertToDTO(ConnectionConfig config) {
        com.database.dto.ConnectionDTO dto = new com.database.dto.ConnectionDTO();
        dto.setId(config.getId());
        dto.setName(config.getName());
        dto.setDatabaseType(config.getDatabaseType());
        dto.setHost(config.getHost());
        dto.setPort(config.getPort());
        dto.setDatabase(config.getDatabase());
        dto.setUsername(config.getUsername());
        dto.setPassword(config.getPassword());
        dto.setSchema(config.getSchema());
        dto.setAutoCommit(config.getAutoCommit());
        return dto;
    }
    
    /**
     * 脚本文件
     */
    private static class ScriptFile {
        private final String fileId;
        private final String fileName;
        private final String content;
        private final List<ParsedSqlStatement> parsedStatements; // 解析后的SQL语句列表
        
        public ScriptFile(String fileId, String fileName, String content) {
            this.fileId = fileId;
            this.fileName = fileName;
            this.content = content;
            this.parsedStatements = null; // 延迟解析
        }
        
        public ScriptFile(String fileId, String fileName, String content, List<ParsedSqlStatement> parsedStatements) {
            this.fileId = fileId;
            this.fileName = fileName;
            this.content = content;
            this.parsedStatements = parsedStatements;
        }
        
        public String getFileId() { return fileId; }
        public String getFileName() { return fileName; }
        public String getContent() { return content; }
        public List<ParsedSqlStatement> getParsedStatements() { return parsedStatements; }
    }
    
    /**
     * 执行状态
     */
    public enum ExecutionStatus {
        PENDING, RUNNING, SUCCESS, FAILED, CANCELLED, COMPLETED, EXECUTED_ROLLED_BACK
    }
    
    /**
     * 脚本执行项
     */
    private static class ScriptExecutionItem {
        private String fileId;
        private String fileName;
        private Integer scriptIndex;
        private String sql;
        private Long connectionId;
        private Integer order;
        private Boolean isBlockStatement;
        private ExecutionStatus status = ExecutionStatus.PENDING;
        private Long executionTime;
        private String errorMessage;
        private Integer affectedRows;
        private String sqlType; // SQL类型：SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, DROP, TRUNCATE等
        
        // Getters and setters
        public String getFileId() { return fileId; }
        public void setFileId(String fileId) { this.fileId = fileId; }
        
        public String getFileName() { return fileName; }
        public void setFileName(String fileName) { this.fileName = fileName; }
        
        public Integer getScriptIndex() { return scriptIndex; }
        public void setScriptIndex(Integer scriptIndex) { this.scriptIndex = scriptIndex; }
        
        public String getSql() { return sql; }
        public void setSql(String sql) { this.sql = sql; }
        
        public Long getConnectionId() { return connectionId; }
        public void setConnectionId(Long connectionId) { this.connectionId = connectionId; }
        
        public Integer getOrder() { return order; }
        public void setOrder(Integer order) { this.order = order; }
        
        public Boolean getIsBlockStatement() { return isBlockStatement; }
        public void setIsBlockStatement(Boolean isBlockStatement) { this.isBlockStatement = isBlockStatement; }
        
        public ExecutionStatus getStatus() { return status; }
        public void setStatus(ExecutionStatus status) { this.status = status; }
        
        public Long getExecutionTime() { return executionTime; }
        public void setExecutionTime(Long executionTime) { this.executionTime = executionTime; }
        
        public String getErrorMessage() { return errorMessage; }
        public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
        
        public Integer getAffectedRows() { return affectedRows; }
        public void setAffectedRows(Integer affectedRows) { this.affectedRows = affectedRows; }
        
        public String getSqlType() { return sqlType; }
        public void setSqlType(String sqlType) { this.sqlType = sqlType; }
        
        public ScriptExecutionItem clone() {
            ScriptExecutionItem clone = new ScriptExecutionItem();
            clone.fileId = this.fileId;
            clone.fileName = this.fileName;
            clone.scriptIndex = this.scriptIndex;
            clone.sql = this.sql;
            clone.connectionId = this.connectionId;
            clone.order = this.order;
            clone.isBlockStatement = this.isBlockStatement;
            clone.sqlType = this.sqlType;
            return clone;
        }
    }
    
    /**
     * 执行任务
     */
    private static class ExecutionTask {
        private final String taskId;
        private final List<ScriptExecutionItem> executionItems;
        private final List<Long> connectionIds;
        private List<StreamingFileWork> streamingWorks = new ArrayList<>();
        private final AtomicInteger executedCount = new AtomicInteger(0);
        private final AtomicInteger successCount = new AtomicInteger(0);
        private final AtomicInteger failedCount = new AtomicInteger(0);
        private final AtomicBoolean cancelled = new AtomicBoolean(false);
        private final AtomicBoolean continueOnError = new AtomicBoolean(false);
        private int threadCount = 1; // 并发执行线程数
        private boolean streamingMode = false;
        private final AtomicLong lastProgressSaveMs = new AtomicLong(0);
        
        private ExecutionStatus status = ExecutionStatus.PENDING;
        private String errorMessage;
        
        public ExecutionTask(String taskId, List<ScriptExecutionItem> executionItems, 
                           List<Long> connectionIds) {
            this.taskId = taskId;
            this.executionItems = executionItems;
            this.connectionIds = connectionIds;
        }
        
        public void setThreadCount(int threadCount) {
            this.threadCount = Math.max(1, threadCount);
        }
        
        public int getThreadCount() {
            return threadCount;
        }
        
        public void addExecutionItem(ScriptExecutionItem item) {
            executionItems.add(item);
        }
        
        public void setStreamingWorks(List<StreamingFileWork> works) {
            this.streamingWorks = works != null ? works : new ArrayList<>();
        }

        public void setStreamingMode(boolean streamingMode) {
            this.streamingMode = streamingMode;
        }

        public boolean isStreamingMode() {
            return streamingMode;
        }

        public AtomicLong getLastProgressSaveMs() {
            return lastProgressSaveMs;
        }
        
        public List<StreamingFileWork> getStreamingWorks() {
            return streamingWorks;
        }
        
        public void cancel() {
            cancelled.set(true);
        }
        
        public boolean isCancelled() {
            return cancelled.get();
        }
        
        public BatchExecutionResponse toResponse() {
            BatchExecutionResponse response = new BatchExecutionResponse();
            response.setTaskId(taskId);
            response.setStatus(status.name());
            
            // 总脚本数：预解析的executionItems + 流式执行标记
            int totalScripts = executionItems.size();
            if (streamingMode || (totalScripts == 0 && !streamingWorks.isEmpty())) {
                // 流式执行模式：无法预知总脚本数，以已执行数为参考
                totalScripts = Math.max(executedCount.get(), 1);
            }
            response.setTotalScripts(totalScripts);
            response.setExecutedScripts(executedCount.get());
            response.setSuccessScripts(successCount.get());
            response.setFailedScripts(failedCount.get());
            
            int progress = totalScripts == 0 ? 100 :
                Math.min(99, executedCount.get() * 100 / totalScripts);
            if (!streamingMode && executedCount.get() >= totalScripts && totalScripts > 0) {
                progress = 100;
            }
            response.setProgress(progress);
            response.setErrorMessage(errorMessage);
            
            // 转换执行结果
            List<BatchExecutionResponse.ScriptExecutionResult> results = new ArrayList<>();
            for (ScriptExecutionItem item : executionItems) {
                BatchExecutionResponse.ScriptExecutionResult result = 
                    new BatchExecutionResponse.ScriptExecutionResult();
                result.setFileId(item.getFileId());
                result.setFileName(item.getFileName());
                result.setScriptIndex(item.getScriptIndex());
                String sql = item.getSql();
                if (sql != null && sql.length() > MAX_SQL_PREVIEW_LENGTH) {
                    sql = sql.substring(0, MAX_SQL_PREVIEW_LENGTH) + "...";
                }
                result.setSql(sql);
                result.setStatus(item.getStatus().name());
                result.setExecutionTime(item.getExecutionTime());
                result.setErrorMessage(item.getErrorMessage());
                result.setAffectedRows(item.getAffectedRows());
                result.setConnectionId(item.getConnectionId());
                results.add(result);
            }
            response.setResults(results);
            
            return response;
        }
        
        // Getters and setters
        public String getTaskId() { return taskId; }
        public List<ScriptExecutionItem> getExecutionItems() { return executionItems; }
        public List<Long> getConnectionIds() { return connectionIds; }
        public AtomicInteger getExecutedCount() { return executedCount; }
        public AtomicInteger getSuccessCount() { return successCount; }
        public AtomicInteger getFailedCount() { return failedCount; }
        public ExecutionStatus getStatus() { return status; }
        public void setStatus(ExecutionStatus status) { this.status = status; }
        public String getErrorMessage() { return errorMessage; }
        public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
        public Boolean getContinueOnError() { return continueOnError.get(); }
        public void setContinueOnError(Boolean continueOnError) { this.continueOnError.set(continueOnError); }
    }
}

