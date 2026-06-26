package com.database.service.ai.impl;

import com.database.dto.ai.*;
import com.database.service.ai.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// @AI-Begin Cp9Tt 20260625 Claude
/**
 * {@link CopilotServiceImpl} 单测：门面对各 AI 子服务的编排转发。
 */
class CopilotServiceImplTest {

    private SQLOptimizationService optimizationService;
    private SQLAuditService auditService;
    private SQLAutocompleteService autocompleteService;
    private SQLErrorFixService errorFixService;
    private CopilotServiceImpl service;

    @BeforeEach
    void setUp() {
        optimizationService = mock(SQLOptimizationService.class);
        auditService = mock(SQLAuditService.class);
        autocompleteService = mock(SQLAutocompleteService.class);
        errorFixService = mock(SQLErrorFixService.class);
        service = new CopilotServiceImpl(optimizationService, auditService,
                autocompleteService, errorFixService);
    }

    @Test
    void optimizeDelegates() {
        SQLOptimizationRequest req = new SQLOptimizationRequest();
        SQLOptimizationResponse resp = new SQLOptimizationResponse();
        when(optimizationService.optimizeSQL(req)).thenReturn(resp);
        assertSame(resp, service.optimize(req));
        verify(optimizationService).optimizeSQL(req);
    }

    @Test
    void auditDelegates() {
        SQLAuditRequest req = new SQLAuditRequest();
        SQLAuditResponse resp = new SQLAuditResponse();
        when(auditService.audit(req)).thenReturn(resp);
        assertSame(resp, service.audit(req));
        verify(auditService).audit(req);
    }

    @Test
    void autocompleteDelegates() {
        SQLAutocompleteRequest req = new SQLAutocompleteRequest();
        SQLAutocompleteResponse resp = new SQLAutocompleteResponse();
        when(autocompleteService.getSuggestions(req)).thenReturn(resp);
        assertSame(resp, service.autocomplete(req));
        verify(autocompleteService).getSuggestions(req);
    }

    @Test
    void fixDelegates() {
        SQLErrorFixRequest req = new SQLErrorFixRequest();
        SQLErrorFixResponse resp = new SQLErrorFixResponse();
        when(errorFixService.analyzeAndFix(req)).thenReturn(resp);
        assertSame(resp, service.fix(req));
        verify(errorFixService).analyzeAndFix(req);
    }
}
// @AI-End Cp9Tt 20260625 Claude
