package com.database.service;

import com.database.common.PageResult;
import com.database.model.AuditLog;

import java.time.LocalDateTime;

// @AI-Begin Au4Sv 20260625 Claude
/**
 * 统一审计服务：采集关键行为并支持检索。
 */
public interface AuditService {

    /**
     * 记录一条审计（由切面调用，内部从上下文/参数解析用户、IP、连接、明细、影响行数）。
     *
     * @param action   操作类型
     * @param args     被审计方法的入参
     * @param result   方法返回值（成功时）
     * @param success  是否成功
     * @param errorMsg 失败信息（成功为 null）
     */
    void save(String action, Object[] args, Object result, boolean success, String errorMsg);

    /**
     * 分页检索审计记录。
     */
    PageResult<AuditLog> search(String username, String action, Long connectionId,
                                LocalDateTime start, LocalDateTime end, int current, int size);
}
// @AI-End Au4Sv 20260625 Claude
