package com.database.service.ai.impl;

import com.database.common.PageResult;
import com.database.dto.ai.AIUsageSummary;
import com.database.model.AIRequestLog;
import com.database.repository.AIRequestLogRepository;
import com.database.service.ai.AIObservabilityService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

// @AI-Begin Ao4Im 20260625 Claude
/**
 * {@link AIObservabilityService} 实现：聚合既有 AIRequestLog（底层已记录，仅对运营暴露）。
 */
@Service
@RequiredArgsConstructor
public class AIObservabilityServiceImpl implements AIObservabilityService {

    private final AIRequestLogRepository repository;

    @Override
    public AIUsageSummary summary() {
        AIUsageSummary summary = new AIUsageSummary();
        summary.setTotalRequests(repository.count());
        summary.setTodayRequests(repository.countByCreatedAtGreaterThanEqual(LocalDate.now().atStartOfDay()));
        summary.setAvgResponseTimeMs(repository.avgResponseTime());
        summary.setTotalTokens(repository.sumTokens());
        fill(summary.getByRequestType(), repository.countGroupByRequestType());
        fill(summary.getByProvider(), repository.countGroupByProvider());
        return summary;
    }

    @Override
    public PageResult<AIRequestLog> logs(int current, int size) {
        Page<AIRequestLog> page = repository.findAllByOrderByCreatedAtDesc(
                PageRequest.of(Math.max(current - 1, 0), size));
        return new PageResult<>(page.getContent(), page.getTotalElements(), current, size);
    }

    /**
     * 将 [key, count] 行映射为 Map（key 为空归入 "unknown"）。
     */
    private void fill(java.util.Map<String, Long> target, List<Object[]> rows) {
        if (rows == null) {
            return;
        }
        for (Object[] row : rows) {
            String key = row[0] != null ? String.valueOf(row[0]) : "unknown";
            long count = row[1] instanceof Number ? ((Number) row[1]).longValue() : 0L;
            target.put(key, count);
        }
    }
}
// @AI-End Ao4Im 20260625 Claude
