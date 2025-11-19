package com.database.service.ai;

import com.database.dto.ai.SQLAuditRequest;
import com.database.dto.ai.SQLAuditResponse;

/**
 * SQL安全审计服务
 */
public interface SQLAuditService {
    
    /**
     * 审计SQL安全风险
     */
    SQLAuditResponse audit(SQLAuditRequest request);
}


