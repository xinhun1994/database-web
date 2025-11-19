package com.database.repository;

import com.database.model.AIRequestLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface AIRequestLogRepository extends JpaRepository<AIRequestLog, Long> {
}

