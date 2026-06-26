package com.database.service.ai.impl;

import com.database.dto.ai.*;
import com.database.service.ai.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

// @AI-Begin Cp2Im 20260625 Claude
/**
 * {@link CopilotService} 实现：纯编排，转发到既有 AI 子服务。
 */
@Service
@RequiredArgsConstructor
public class CopilotServiceImpl implements CopilotService {

    private final SQLOptimizationService sqlOptimizationService;
    private final SQLAuditService sqlAuditService;
    private final SQLAutocompleteService sqlAutocompleteService;
    private final SQLErrorFixService sqlErrorFixService;

    @Override
    public SQLOptimizationResponse optimize(SQLOptimizationRequest request) {
        return sqlOptimizationService.optimizeSQL(request);
    }

    @Override
    public SQLAuditResponse audit(SQLAuditRequest request) {
        return sqlAuditService.audit(request);
    }

    @Override
    public SQLAutocompleteResponse autocomplete(SQLAutocompleteRequest request) {
        return sqlAutocompleteService.getSuggestions(request);
    }

    @Override
    public SQLErrorFixResponse fix(SQLErrorFixRequest request) {
        return sqlErrorFixService.analyzeAndFix(request);
    }
}
// @AI-End Cp2Im 20260625 Claude
