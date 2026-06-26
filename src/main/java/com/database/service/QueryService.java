package com.database.service;

import com.database.common.PageResult;
import com.database.dto.GuardResult;
import com.database.dto.QueryDTO;
import com.database.dto.UpdateDTO;

import java.util.Map;

public interface QueryService {
    PageResult<Map<String, Object>> executeQuery(QueryDTO dto);

    int executeUpdate(QueryDTO dto);

    // @AI-Begin Qs7In 20260625 Claude
    /**
     * 执行前预检：返回是否拦截/需确认/命中规则/预估影响行数。
     */
    GuardResult inspect(QueryDTO dto);
    // @AI-End Qs7In 20260625 Claude
    
    void updateRecord(UpdateDTO dto);
    
    void setAutoCommit(Long connectionId, boolean autoCommit);
    
    void commit(Long connectionId);
    
    void rollback(Long connectionId);
}

