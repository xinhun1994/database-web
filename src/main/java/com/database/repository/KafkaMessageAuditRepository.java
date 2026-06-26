package com.database.repository;

import com.database.model.KafkaMessageAudit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KafkaMessageAuditRepository extends JpaRepository<KafkaMessageAudit, Long> {
}
