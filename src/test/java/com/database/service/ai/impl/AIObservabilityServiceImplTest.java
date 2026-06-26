package com.database.service.ai.impl;

import com.database.dto.ai.AIUsageSummary;
import com.database.repository.AIRequestLogRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// @AI-Begin Ao9Tt 20260625 Claude
/**
 * {@link AIObservabilityServiceImpl} 单测：聚合统计映射。
 */
class AIObservabilityServiceImplTest {

    private AIRequestLogRepository repository;
    private AIObservabilityServiceImpl service;

    @BeforeEach
    void setUp() {
        repository = mock(AIRequestLogRepository.class);
        service = new AIObservabilityServiceImpl(repository);
    }

    @Test
    void summaryAggregatesCountsAndMaps() {
        when(repository.count()).thenReturn(100L);
        when(repository.countByCreatedAtGreaterThanEqual(any(LocalDateTime.class))).thenReturn(10L);
        when(repository.avgResponseTime()).thenReturn(250.0);
        when(repository.sumTokens()).thenReturn(5000L);
        List<Object[]> typeRows = new ArrayList<>();
        typeRows.add(new Object[]{"CHAT", 60L});
        typeRows.add(new Object[]{"SQL_OPTIMIZATION", 40L});
        when(repository.countGroupByRequestType()).thenReturn(typeRows);
        List<Object[]> providerRows = new ArrayList<>();
        providerRows.add(new Object[]{"doubao", 100L});
        when(repository.countGroupByProvider()).thenReturn(providerRows);

        AIUsageSummary summary = service.summary();

        assertEquals(100L, summary.getTotalRequests());
        assertEquals(10L, summary.getTodayRequests());
        assertEquals(250.0, summary.getAvgResponseTimeMs());
        assertEquals(5000L, summary.getTotalTokens());
        assertEquals(60L, summary.getByRequestType().get("CHAT"));
        assertEquals(40L, summary.getByRequestType().get("SQL_OPTIMIZATION"));
        assertEquals(100L, summary.getByProvider().get("doubao"));
    }

    @Test
    void summaryHandlesNullGroupKey() {
        when(repository.count()).thenReturn(1L);
        when(repository.countByCreatedAtGreaterThanEqual(any(LocalDateTime.class))).thenReturn(0L);
        when(repository.avgResponseTime()).thenReturn(null);
        when(repository.sumTokens()).thenReturn(0L);
        List<Object[]> typeRows = new ArrayList<>();
        typeRows.add(new Object[]{null, 1L});
        when(repository.countGroupByRequestType()).thenReturn(typeRows);
        when(repository.countGroupByProvider()).thenReturn(Collections.emptyList());

        AIUsageSummary summary = service.summary();
        assertEquals(1L, summary.getByRequestType().get("unknown"));
        assertNull(summary.getAvgResponseTimeMs());
    }
}
// @AI-End Ao9Tt 20260625 Claude
