package com.database.controller;

import com.database.annotation.RequireRole;
import com.database.common.PageResult;
import com.database.common.Result;
import com.database.dto.batch.BatchExecutionRecordDTO;
import com.database.dto.batch.BatchExecutionRequest;
import com.database.dto.batch.BatchExecutionResponse;
import com.database.service.BatchExecutionService;
import com.database.service.impl.BatchExecutionServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.validation.Valid;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 批量执行Controller
 */
@RestController
@RequestMapping("/api/batch-execution")
@RequiredArgsConstructor
@Slf4j
public class BatchExecutionController {
    
    private final BatchExecutionService batchExecutionService;
    private final BatchExecutionServiceImpl batchExecutionServiceImpl;
    
    /**
     * 上传SQL文件
     * @param parseSql 是否在上传时解析SQL，默认true。为false时仅上传不解析，执行时再解析
     */
    @PostMapping("/upload")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<UploadResponse> uploadFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "parseSql", defaultValue = "true") Boolean parseSql) {
        try {
            if (file.isEmpty()) {
                return Result.error("文件不能为空");
            }
            
            String fileName = file.getOriginalFilename();
            if (fileName == null || !fileName.toLowerCase().endsWith(".sql")) {
                return Result.error("只支持上传.sql文件");
            }
            
            String content = new String(file.getBytes(), StandardCharsets.UTF_8);
            String fileId = UUID.randomUUID().toString();
            
            if (Boolean.FALSE.equals(parseSql)) {
                // 不解析：仅存储文件内容，执行时再解析
                long startTime = System.currentTimeMillis();
                batchExecutionServiceImpl.uploadScriptFileWithoutParsing(fileName, content, fileId);
                long uploadTime = System.currentTimeMillis() - startTime;
                
                UploadResponse response = new UploadResponse();
                response.setFileId(fileId);
                response.setFileName(fileName);
                response.setFileSize(file.getSize());
                response.setContent(content);
                response.setSqlCount(null); // 未解析
                response.setUploadTime(uploadTime);
                return Result.success(response);
            }
            
            // 解析SQL：先创建进度信息，解析在后台异步进行
            BatchExecutionServiceImpl.ParseProgressInfo progressInfo = 
                new BatchExecutionServiceImpl.ParseProgressInfo(fileId, fileName, (long) content.length());
            batchExecutionServiceImpl.getParseProgressStorage().put(fileId, progressInfo);
            
            batchExecutionServiceImpl.getUploadExecutor().submit(() -> {
                try {
                    batchExecutionServiceImpl.uploadScriptFile(fileName, content, fileId);
                } catch (Exception e) {
                    log.error("异步解析SQL文件失败: fileId={}", fileId, e);
                    progressInfo.setStatus(BatchExecutionServiceImpl.ParseProgressInfo.ParseStatus.FAILED);
                    progressInfo.setErrorMessage(e.getMessage());
                }
            });
            
            UploadResponse response = new UploadResponse();
            response.setFileId(fileId);
            response.setFileName(fileName);
            response.setFileSize(file.getSize());
            response.setContent(content);
            response.setSqlCount(0); // 解析中
            response.setUploadTime(0L);
            return Result.success(response);
        } catch (IOException e) {
            log.error("上传文件失败", e);
            return Result.error("上传文件失败: " + e.getMessage());
        }
    }
    
    /**
     * 批量上传SQL文件（并行处理优化）
     * @param parseSql 是否在上传时解析SQL，默认true
     */
    @PostMapping("/upload-multiple")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<List<UploadResponse>> uploadMultipleFiles(
            @RequestParam("files") MultipartFile[] files,
            @RequestParam(value = "parseSql", defaultValue = "true") Boolean parseSql) {
        try {
            List<UploadResponse> responses = Collections.synchronizedList(new ArrayList<>());
            boolean doParse = Boolean.TRUE.equals(parseSql);
            
            List<CompletableFuture<UploadResponse>> futures = new ArrayList<>();
            
            for (MultipartFile file : files) {
                if (file.isEmpty()) {
                    continue;
                }
                
                CompletableFuture<UploadResponse> future = CompletableFuture.supplyAsync(() -> {
                    try {
                        String fileName = file.getOriginalFilename();
                        String content = new String(file.getBytes(), StandardCharsets.UTF_8);
                        long startTime = System.currentTimeMillis();
                        String fileId;
                        
                        if (doParse) {
                            fileId = batchExecutionService.uploadScriptFile(fileName, content);
                        } else {
                            fileId = batchExecutionServiceImpl.uploadScriptFileWithoutParsing(fileName, content);
                        }
                        long uploadTime = System.currentTimeMillis() - startTime;
                        
                        BatchExecutionServiceImpl.FileParseInfo parseInfo = 
                            batchExecutionServiceImpl.getFileParseInfo(fileId);
                        
                        UploadResponse response = new UploadResponse();
                        response.setFileId(fileId);
                        response.setFileName(fileName);
                        response.setFileSize(file.getSize());
                        response.setContent(content);
                        response.setSqlCount(doParse ? parseInfo.getSqlCount() : null);
                        response.setUploadTime(uploadTime);
                        
                        if (parseInfo.getSqlStatements() != null) {
                            List<SqlStatementInfo> sqlInfos = new ArrayList<>();
                            int maxShow = Math.min(100, parseInfo.getSqlStatements().size());
                            for (int i = 0; i < maxShow; i++) {
                                BatchExecutionServiceImpl.SqlStatementInfo sqlInfo = parseInfo.getSqlStatements().get(i);
                                SqlStatementInfo info = new SqlStatementInfo();
                                info.setIndex(sqlInfo.getIndex());
                                info.setSql(sqlInfo.getSql());
                                info.setIsBlockStatement(sqlInfo.getIsBlockStatement());
                                info.setSqlLength(sqlInfo.getSqlLength());
                                sqlInfos.add(info);
                            }
                            response.setSqlStatements(sqlInfos);
                        }
                        
                        return response;
                    } catch (Exception e) {
                        log.error("处理文件失败: {}", file.getOriginalFilename(), e);
                        // 返回错误响应
                        UploadResponse errorResponse = new UploadResponse();
                        errorResponse.setFileName(file.getOriginalFilename());
                        errorResponse.setFileSize(file.getSize());
                        // 可以通过其他字段标记错误
                        return errorResponse;
                    }
                }, batchExecutionServiceImpl.getUploadExecutor());
                
                futures.add(future);
            }
            
            // 等待所有文件处理完成
            CompletableFuture<Void> allFutures = CompletableFuture.allOf(
                futures.toArray(new CompletableFuture[0])
            );
            
            allFutures.get(); // 等待所有任务完成
            
            // 收集所有结果
            for (CompletableFuture<UploadResponse> future : futures) {
                try {
                    UploadResponse response = future.get();
                    if (response != null) {
                responses.add(response);
                    }
                } catch (Exception e) {
                    log.error("获取文件处理结果失败", e);
                }
            }
            
            log.info("批量上传完成: 总文件数={}, 成功数={}", files.length, responses.size());
            return Result.success(responses);
        } catch (Exception e) {
            log.error("批量上传文件失败", e);
            return Result.error("批量上传文件失败: " + e.getMessage());
        }
    }
    
    /**
     * 开始批量执行
     */
    @PostMapping("/start")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<StartExecutionResponse> startExecution(@Valid @RequestBody BatchExecutionRequest request) {
        try {
            String taskId = batchExecutionService.startBatchExecution(request);
            
            StartExecutionResponse response = new StartExecutionResponse();
            response.setTaskId(taskId);
            
            return Result.success(response);
        } catch (Exception e) {
            log.error("开始批量执行失败", e);
            return Result.error("开始批量执行失败: " + e.getMessage());
        }
    }
    
    /**
     * 获取执行进度
     */
    @GetMapping("/progress/{taskId}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<BatchExecutionResponse> getProgress(@PathVariable String taskId) {
        try {
            BatchExecutionResponse response = batchExecutionService.getExecutionProgress(taskId);
            return Result.success(response);
        } catch (Exception e) {
            log.error("获取执行进度失败", e);
            return Result.error("获取执行进度失败: " + e.getMessage());
        }
    }
    
    /**
     * 获取文件解析进度
     */
    @GetMapping("/parse-progress/{fileIdOrUploadId}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<ParseProgressResponse> getParseProgress(@PathVariable String fileIdOrUploadId) {
        try {
            BatchExecutionServiceImpl.ParseProgressInfo progressInfo = 
                batchExecutionServiceImpl.getParseProgress(fileIdOrUploadId);
            
            if (progressInfo == null) {
                return Result.error("解析进度信息不存在");
            }
            
            ParseProgressResponse response = new ParseProgressResponse();
            response.setFileId(progressInfo.getFileId());
            response.setFileName(progressInfo.getFileName());
            response.setFileSize(progressInfo.getFileSize());
            response.setStatus(progressInfo.getStatus().name());
            response.setProgress(progressInfo.getProgress());
            response.setTotalSegments(progressInfo.getTotalSegments());
            response.setCompletedSegments(progressInfo.getCompletedSegments());
            response.setSqlCount(progressInfo.getSqlCount());
            response.setParseTime(progressInfo.getParseTime());
            response.setErrorMessage(progressInfo.getErrorMessage());
            
            return Result.success(response);
        } catch (Exception e) {
            log.error("获取解析进度失败", e);
            return Result.error("获取解析进度失败: " + e.getMessage());
        }
    }
    
    /**
     * 执行出错时用户决策：继续或停止（仅边解析边执行且 promptOnError 时有效）
     */
    @PostMapping("/error-decision/{taskId}")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<Void> submitErrorDecision(
            @PathVariable String taskId,
            @RequestBody ErrorDecisionRequest request) {
        try {
            batchExecutionServiceImpl.submitErrorDecision(taskId, 
                Boolean.TRUE.equals(request.getContinue()));
            return Result.success(null);
        } catch (Exception e) {
            log.error("提交错误决策失败: taskId={}", taskId, e);
            return Result.error("操作失败: " + e.getMessage());
        }
    }
    
    /**
     * 中断执行
     */
    @PostMapping("/cancel/{taskId}")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<Void> cancelExecution(@PathVariable String taskId) {
        try {
            batchExecutionService.cancelExecution(taskId);
            return Result.success(null);
        } catch (Exception e) {
            log.error("中断执行失败", e);
            return Result.error("中断执行失败: " + e.getMessage());
        }
    }
    
    /**
     * 更新SQL并重新执行
     */
    @PostMapping("/retry/{taskId}")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<StartExecutionResponse> retryExecution(
            @PathVariable String taskId,
            @RequestBody RetryExecutionRequest request) {
        try {
            List<BatchExecutionService.ScriptUpdate> updates = new ArrayList<>();
            for (ScriptUpdateInfo info : request.getScriptUpdates()) {
                updates.add(new BatchExecutionService.ScriptUpdate(
                    info.getFileId(),
                    info.getScriptIndex(),
                    info.getNewSql()
                ));
            }
            
            String newTaskId = batchExecutionService.retryExecution(taskId, updates);
            
            StartExecutionResponse response = new StartExecutionResponse();
            response.setTaskId(newTaskId);
            
            return Result.success(response);
        } catch (Exception e) {
            log.error("重新执行失败", e);
            return Result.error("重新执行失败: " + e.getMessage());
        }
    }
    
    /**
     * 获取所有任务ID列表
     */
    @GetMapping("/tasks")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<List<String>> getAllTasks() {
        try {
            List<String> taskIds = batchExecutionService.getAllTaskIds();
            return Result.success(taskIds);
        } catch (Exception e) {
            log.error("获取任务列表失败", e);
            return Result.error("获取任务列表失败: " + e.getMessage());
        }
    }
    
    /**
     * 查询执行记录（分页）
     */
    @GetMapping("/records")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<PageResult<BatchExecutionRecordDTO>> queryRecords(
            @RequestParam(defaultValue = "1") Integer current,
            @RequestParam(defaultValue = "10") Integer size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword) {
        try {
            PageResult<BatchExecutionRecordDTO> result = batchExecutionServiceImpl.queryRecords(
                current, size, status, keyword);
            return Result.success(result);
        } catch (Exception e) {
            log.error("查询执行记录失败", e);
            return Result.error("查询执行记录失败: " + e.getMessage());
        }
    }
    
    /**
     * 根据任务ID获取执行记录
     */
    @GetMapping("/records/{taskId}")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<BatchExecutionRecordDTO> getRecordByTaskId(@PathVariable String taskId) {
        try {
            BatchExecutionRecordDTO record = batchExecutionServiceImpl.getRecordByTaskId(taskId);
            return Result.success(record);
        } catch (Exception e) {
            log.error("获取执行记录失败", e);
            return Result.error("获取执行记录失败: " + e.getMessage());
        }
    }
    
    /**
     * 删除执行记录
     */
    @DeleteMapping("/records/{id}")
    @RequireRole({"ADMIN"})
    public Result<Void> deleteRecord(@PathVariable Long id) {
        try {
            batchExecutionServiceImpl.deleteRecord(id);
            return Result.success(null);
        } catch (Exception e) {
            log.error("删除执行记录失败", e);
            return Result.error("删除执行记录失败: " + e.getMessage());
        }
    }
    
    /**
     * 批量删除执行记录
     */
    @DeleteMapping("/records")
    @RequireRole({"ADMIN"})
    public Result<Void> deleteRecords(@RequestBody List<Long> ids) {
        try {
            batchExecutionServiceImpl.deleteRecords(ids);
            return Result.success(null);
        } catch (Exception e) {
            log.error("批量删除执行记录失败", e);
            return Result.error("批量删除执行记录失败: " + e.getMessage());
        }
    }
    
    /**
     * 清除所有执行记录
     */
    @DeleteMapping("/records/all")
    @RequireRole({"ADMIN"})
    public Result<Void> clearAllRecords() {
        try {
            batchExecutionServiceImpl.clearAllRecords();
            return Result.success(null);
        } catch (Exception e) {
            log.error("清除所有执行记录失败", e);
            return Result.error("清除所有执行记录失败: " + e.getMessage());
        }
    }
    
    /**
     * 上传响应
     */
    public static class UploadResponse {
        private String fileId;
        private String fileName;
        private Long fileSize;
        private String content;
        private Integer sqlCount; // 解析出的SQL语句数量
        private Long uploadTime; // 上传和解析耗时（毫秒）
        private List<SqlStatementInfo> sqlStatements; // SQL语句详情
        
        public String getFileId() { return fileId; }
        public void setFileId(String fileId) { this.fileId = fileId; }
        
        public String getFileName() { return fileName; }
        public void setFileName(String fileName) { this.fileName = fileName; }
        
        public Long getFileSize() { return fileSize; }
        public void setFileSize(Long fileSize) { this.fileSize = fileSize; }
        
        public String getContent() { return content; }
        public void setContent(String content) { this.content = content; }
        
        public Integer getSqlCount() { return sqlCount; }
        public void setSqlCount(Integer sqlCount) { this.sqlCount = sqlCount; }
        
        public Long getUploadTime() { return uploadTime; }
        public void setUploadTime(Long uploadTime) { this.uploadTime = uploadTime; }
        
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
    
    /**
     * 开始执行响应
     */
    public static class StartExecutionResponse {
        private String taskId;
        
        public String getTaskId() { return taskId; }
        public void setTaskId(String taskId) { this.taskId = taskId; }
    }
    
    /**
     * 错误决策请求（继续/停止）
     */
    public static class ErrorDecisionRequest {
        private Boolean continue_;  // continue 为 Java 关键字，用 continue_ 或 getContinue()
        
        public Boolean getContinue() { return continue_; }
        public void setContinue(Boolean c) { this.continue_ = c; }
    }
    
    /**
     * 重新执行请求
     */
    public static class RetryExecutionRequest {
        private List<ScriptUpdateInfo> scriptUpdates;
        
        public List<ScriptUpdateInfo> getScriptUpdates() { return scriptUpdates; }
        public void setScriptUpdates(List<ScriptUpdateInfo> scriptUpdates) { this.scriptUpdates = scriptUpdates; }
    }
    
    /**
     * SQL更新信息
     */
    public static class ScriptUpdateInfo {
        private String fileId;
        private Integer scriptIndex;
        private String newSql;
        
        public String getFileId() { return fileId; }
        public void setFileId(String fileId) { this.fileId = fileId; }
        
        public Integer getScriptIndex() { return scriptIndex; }
        public void setScriptIndex(Integer scriptIndex) { this.scriptIndex = scriptIndex; }
        
        public String getNewSql() { return newSql; }
        public void setNewSql(String newSql) { this.newSql = newSql; }
    }
    
    /**
     * 分片上传初始化响应
     */
    public static class ChunkUploadInitResponse {
        private String uploadId;
        private Integer chunkSize;
        private Integer totalChunks;
        
        public String getUploadId() { return uploadId; }
        public void setUploadId(String uploadId) { this.uploadId = uploadId; }
        
        public Integer getChunkSize() { return chunkSize; }
        public void setChunkSize(Integer chunkSize) { this.chunkSize = chunkSize; }
        
        public Integer getTotalChunks() { return totalChunks; }
        public void setTotalChunks(Integer totalChunks) { this.totalChunks = totalChunks; }
    }
    
    /**
     * 分片上传响应
     */
    public static class ChunkUploadResponse {
        private Boolean success;
        private Integer chunkIndex;
        
        public Boolean getSuccess() { return success; }
        public void setSuccess(Boolean success) { this.success = success; }
        
        public Integer getChunkIndex() { return chunkIndex; }
        public void setChunkIndex(Integer chunkIndex) { this.chunkIndex = chunkIndex; }
    }
    
    /**
     * 解析进度响应
     */
    public static class ParseProgressResponse {
        private String fileId;
        private String fileName;
        private Long fileSize;
        private String status; // PARSING, COMPLETED, FAILED
        private Integer progress; // 0-100
        private Integer totalSegments;
        private Integer completedSegments;
        private Integer sqlCount;
        private Long parseTime;
        private String errorMessage;
        
        public String getFileId() { return fileId; }
        public void setFileId(String fileId) { this.fileId = fileId; }
        
        public String getFileName() { return fileName; }
        public void setFileName(String fileName) { this.fileName = fileName; }
        
        public Long getFileSize() { return fileSize; }
        public void setFileSize(Long fileSize) { this.fileSize = fileSize; }
        
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        
        public Integer getProgress() { return progress; }
        public void setProgress(Integer progress) { this.progress = progress; }
        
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
    }
}

