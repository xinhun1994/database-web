package com.database.service;

import com.database.common.PageResult;
import com.database.model.QueryHistory;

import java.time.LocalDateTime;

public interface QueryHistoryService {
    
    QueryHistory save(QueryHistory history);
    
    PageResult<QueryHistory> findByConnectionId(Long connectionId, Integer current, Integer size);
    
    PageResult<QueryHistory> findAll(Integer current, Integer size);
    
    PageResult<QueryHistory> search(String keyword, Long connectionId, Integer current, Integer size);
    
    QueryHistory findById(Long id);
    
    void deleteById(Long id);
    
    void deleteOldRecords(int daysToKeep);
    
    int clearHistory(LocalDateTime startTime, LocalDateTime endTime, Boolean deleteAll);
}

