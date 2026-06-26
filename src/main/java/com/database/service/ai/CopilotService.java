package com.database.service.ai;

import com.database.dto.ai.*;

// @AI-Begin Cp1Sv 20260625 Claude
/**
 * AI Copilot 聚合门面：编排既有 AI 子服务（优化/审计/补全/纠错），对前端暴露统一入口，不重写底层。
 */
public interface CopilotService {

    SQLOptimizationResponse optimize(SQLOptimizationRequest request);

    SQLAuditResponse audit(SQLAuditRequest request);

    SQLAutocompleteResponse autocomplete(SQLAutocompleteRequest request);

    SQLErrorFixResponse fix(SQLErrorFixRequest request);
}
// @AI-End Cp1Sv 20260625 Claude
