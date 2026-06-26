package com.database.service;

import com.database.dto.GuardResult;
import com.database.model.ConnectionConfig;

// @AI-Begin Sg3Sv 20260625 Claude
/**
 * 危险 SQL 静态拦截 + 影响行数前置预估服务。
 */
public interface SqlGuardService {

    /**
     * 在执行前对 SQL 做安全预检。
     *
     * @param sql  待执行 SQL
     * @param conn 目标连接配置（含写保护模式）
     * @return 预检结果（是否拦截/是否需确认/命中规则/预估行数）
     */
    GuardResult inspect(String sql, ConnectionConfig conn);
}
// @AI-End Sg3Sv 20260625 Claude
