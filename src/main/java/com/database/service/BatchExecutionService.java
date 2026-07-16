package com.database.service;

import com.database.dto.batch.BatchExecutionRequest;
import com.database.dto.batch.BatchExecutionResponse;

import java.util.List;

/**
 * 批量执行服务接口
 */
public interface BatchExecutionService {
    
    /**
     * 上传SQL文件
     * @param fileName 文件名
     * @param content 文件内容
     * @return 文件ID
     */
    String uploadScriptFile(String fileName, String content);
    
    /**
     * 初始化分片上传
     * @param fileName 文件名
     * @param fileSize 文件总大小
     * @param chunkSize 分片大小
     * @return 上传ID
     */
    String initChunkUpload(String fileName, Long fileSize, Integer chunkSize);
    
    /**
     * 上传文件分片
     * @param uploadId 上传ID
     * @param chunkIndex 分片索引
     * @param chunkData 分片数据
     * @return 是否上传成功
     */
    boolean uploadChunk(String uploadId, Integer chunkIndex, byte[] chunkData);
    
    /**
     * 完成分片上传并解析SQL
     * @param uploadId 上传ID
     * @return 文件ID
     */
    String completeChunkUpload(String uploadId);
    
    /**
     * 开始批量执行
     * @param request 执行请求
     * @return 执行任务ID
     */
    String startBatchExecution(BatchExecutionRequest request);

    // @AI-Begin pQ9rT 20260701 Claude
    /**
     * 每个文件单独创建一个执行任务
     * @param request 执行请求（包含多个文件）
     * @return 任务ID列表
     */
    List<String> startBatchExecutionPerFile(BatchExecutionRequest request);
    // @AI-End pQ9rT 20260701 Claude

    /**
     * 获取执行进度
     * @param taskId 任务ID
     * @return 执行响应
     */
    BatchExecutionResponse getExecutionProgress(String taskId);
    
    /**
     * 中断执行
     * @param taskId 任务ID
     */
    void cancelExecution(String taskId);
    
    /**
     * 更新SQL并重新执行（从失败点继续）
     * @param taskId 任务ID
     * @param scriptUpdates SQL更新列表（fileId, scriptIndex, newSql）
     * @return 新的任务ID
     */
    String retryExecution(String taskId, List<ScriptUpdate> scriptUpdates);

    /**
     * 从历史记录继续执行失败任务
     * @param taskId 历史记录的任务ID
     * @param onlyFailed 是否只重试失败的任务，false表示重试所有未成功执行的任务
     * @param scriptUpdates SQL更新列表（可选，用于修改SQL后重试）
     * @return 新的任务ID
     */
    // @AI-Begin H7xKp 20260707 Claude
    String retryFromRecord(String taskId, boolean onlyFailed, List<ScriptUpdate> scriptUpdates);
    // @AI-End H7xKp 20260707 Claude

    /**
     * 批量重试执行历史记录中的任务
     * @param taskIds 历史记录的任务ID列表
     * @return 新任务ID列表
     */
    List<String> batchRetryFromRecords(List<String> taskIds);
    
    /**
     * 获取所有执行任务列表
     * @return 任务ID列表
     */
    List<String> getAllTaskIds();
    
    /**
     * SQL更新信息
     */
    class ScriptUpdate {
        private String fileId;
        private Integer scriptIndex;
        private String newSql;
        
        public ScriptUpdate(String fileId, Integer scriptIndex, String newSql) {
            this.fileId = fileId;
            this.scriptIndex = scriptIndex;
            this.newSql = newSql;
        }
        
        public String getFileId() {
            return fileId;
        }
        
        public Integer getScriptIndex() {
            return scriptIndex;
        }
        
        public String getNewSql() {
            return newSql;
        }
    }
}

