package com.database.repository;

import com.database.model.SlowQueryLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

// @AI-Begin Sq2Rp 20260625 Claude
@Repository
public interface SlowQueryLogRepository extends JpaRepository<SlowQueryLog, Long> {
    Page<SlowQueryLog> findAllByOrderByCreateTimeDesc(Pageable pageable);
}
// @AI-End Sq2Rp 20260625 Claude
