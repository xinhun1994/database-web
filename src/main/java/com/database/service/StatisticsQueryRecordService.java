package com.database.service;

import com.database.common.PageResult;
import com.database.dto.StatisticsQueryRequest;
import com.database.dto.StatisticsQueryResult;

import java.util.List;
import java.util.Map;

public interface StatisticsQueryRecordService {
    
    /**
     * 保存统计查询执行记录
     */
    void saveRecord(StatisticsQueryRequest request, 
                    List<StatisticsQueryResult> allResults,
                    Long executionTimeMs,
                    String status,
                    String errorMessage);
    
    /**
     * 分页查询执行记录
     */
    PageResult<StatisticsQueryRecordDTO> findAll(Integer current, Integer size);
    
    /**
     * 搜索执行记录
     */
    PageResult<StatisticsQueryRecordDTO> search(String keyword, Integer current, Integer size);
    
    /**
     * 根据状态搜索
     */
    PageResult<StatisticsQueryRecordDTO> searchByStatus(String status, String keyword, Integer current, Integer size);
    
    /**
     * 根据ID查询
     */
    StatisticsQueryRecordDTO findById(Long id);
    
    /**
     * 删除记录
     */
    void deleteById(Long id);
    
    /**
     * DTO类
     */
    class StatisticsQueryRecordDTO {
        private Long id;
        private String sql;
        private List<Long> connectionIds;
        private List<String> connectionNames;
        private String executionStatus;
        private String errorMessage;
        private Long totalRecords;
        private Long executionTimeMs;
        private Integer pageSize;
        private Integer maxRows;
        private Map<String, Object> resultSummary;
        private String username;
        private java.time.LocalDateTime createTime;
        
        // Getters and Setters
        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public String getSql() { return sql; }
        public void setSql(String sql) { this.sql = sql; }
        public List<Long> getConnectionIds() { return connectionIds; }
        public void setConnectionIds(List<Long> connectionIds) { this.connectionIds = connectionIds; }
        public List<String> getConnectionNames() { return connectionNames; }
        public void setConnectionNames(List<String> connectionNames) { this.connectionNames = connectionNames; }
        public String getExecutionStatus() { return executionStatus; }
        public void setExecutionStatus(String executionStatus) { this.executionStatus = executionStatus; }
        public String getErrorMessage() { return errorMessage; }
        public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
        public Long getTotalRecords() { return totalRecords; }
        public void setTotalRecords(Long totalRecords) { this.totalRecords = totalRecords; }
        public Long getExecutionTimeMs() { return executionTimeMs; }
        public void setExecutionTimeMs(Long executionTimeMs) { this.executionTimeMs = executionTimeMs; }
        public Integer getPageSize() { return pageSize; }
        public void setPageSize(Integer pageSize) { this.pageSize = pageSize; }
        public Integer getMaxRows() { return maxRows; }
        public void setMaxRows(Integer maxRows) { this.maxRows = maxRows; }
        public Map<String, Object> getResultSummary() { return resultSummary; }
        public void setResultSummary(Map<String, Object> resultSummary) { this.resultSummary = resultSummary; }
        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }
        public java.time.LocalDateTime getCreateTime() { return createTime; }
        public void setCreateTime(java.time.LocalDateTime createTime) { this.createTime = createTime; }
    }
}

