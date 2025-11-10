package com.database.service;

import com.database.common.PageResult;
import com.database.dto.QueryDTO;
import com.database.dto.UpdateDTO;

import java.util.Map;

public interface QueryService {
    PageResult<Map<String, Object>> executeQuery(QueryDTO dto);
    
    int executeUpdate(QueryDTO dto);
    
    void updateRecord(UpdateDTO dto);
    
    void setAutoCommit(Long connectionId, boolean autoCommit);
    
    void commit(Long connectionId);
    
    void rollback(Long connectionId);
}

