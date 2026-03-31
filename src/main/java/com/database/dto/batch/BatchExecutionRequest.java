package com.database.dto.batch;

import lombok.Data;
import java.util.List;

/**
 * 批量执行请求
 */
@Data
public class BatchExecutionRequest {
    /**
     * 脚本文件列表
     */
    private List<ScriptFileInfo> scriptFiles;
    
    /**
     * 数据源连接ID列表（按顺序执行）
     */
    private List<Long> connectionIds;
    
    /**
     * 是否在失败时继续执行
     */
    private Boolean continueOnError = false;
    
    /**
     * 出错时是否提示用户选择（仅边解析边执行模式有效）：继续或停止
     */
    private Boolean promptOnError = false;
    
    /**
     * 并发执行线程数（仅在不解析SQL模式下有效）
     * 1 = 顺序执行（默认）
     * >1 = 并发执行
     */
    private Integer threadCount = 1;
    
    /**
     * 脚本文件信息
     */
    @Data
    public static class ScriptFileInfo {
        /**
         * 文件ID（上传后返回）
         */
        private String fileId;
        
        /**
         * 文件名
         */
        private String fileName;
        
        /**
         * 文件内容（SQL脚本）
         */
        private String content;
        
        /**
         * 执行顺序
         */
        private Integer order;
        
        /**
         * 关联的数据源连接ID（兼容字段，后续将废弃）
         */
        private Long connectionId;

        /**
         * 关联的数据源连接ID列表
         */
        private List<Long> connectionIds;
    }
}

