package com.database.repository;

import com.database.model.AIRequestLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface AIRequestLogRepository extends JpaRepository<AIRequestLog, Long> {

    // @AI-Begin Ao1Rp 20260625 Claude
    long countByCreatedAtGreaterThanEqual(LocalDateTime start);

    @Query("SELECT AVG(r.responseTime) FROM AIRequestLog r")
    Double avgResponseTime();

    @Query("SELECT COALESCE(SUM(r.tokensUsed), 0) FROM AIRequestLog r")
    long sumTokens();

    @Query("SELECT r.requestType, COUNT(r) FROM AIRequestLog r GROUP BY r.requestType")
    List<Object[]> countGroupByRequestType();

    @Query("SELECT r.provider, COUNT(r) FROM AIRequestLog r GROUP BY r.provider")
    List<Object[]> countGroupByProvider();

    Page<AIRequestLog> findAllByOrderByCreatedAtDesc(Pageable pageable);
    // @AI-End Ao1Rp 20260625 Claude
}

