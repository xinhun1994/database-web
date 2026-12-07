package com.database.service;

import com.database.common.PageResult;
// @AI-Begin C3gX7 20261204 Claude Code
import com.database.dto.DeleteRecordsDTO;
// @AI-End C3gX7 20261204 Claude Code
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

    // @AI-Begin M7qL2 20261204 Claude Code
    /** 按 ROWID 删除查询结果行，返回实际删除行数（仅 Oracle/达梦 支持） */
    int deleteRecords(DeleteRecordsDTO dto);
    // @AI-End M7qL2 20261204 Claude Code

    // @AI-Begin J1bT3 20261016 Claude Code
    // 事务操作增加页签会话维度：sessionId 非空时作用于该页签独立的物理连接，页签间事务互不干扰
    void setAutoCommit(Long connectionId, boolean autoCommit, String sessionId);

    void commit(Long connectionId, String sessionId);

    void rollback(Long connectionId, String sessionId);
    // @AI-End J1bT3 20261016 Claude Code
}

