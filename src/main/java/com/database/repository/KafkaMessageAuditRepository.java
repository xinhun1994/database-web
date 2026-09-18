package com.database.repository;

import com.database.model.KafkaMessageAudit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;

public interface KafkaMessageAuditRepository extends JpaRepository<KafkaMessageAudit, Long> {

    // @AI-Begin r5T9w 20260909 Claude
    /** 按连接与删除时间分页查询审计记录，新记录在前 */
    Page<KafkaMessageAudit> findByConnectionIdAndDeletedAtBetweenOrderByDeletedAtDesc(
        Long connectionId, LocalDateTime from, LocalDateTime to, Pageable pageable);

    /** 按连接、Topic 与删除时间分页查询审计记录，新记录在前 */
    Page<KafkaMessageAudit> findByConnectionIdAndTopicAndDeletedAtBetweenOrderByDeletedAtDesc(
        Long connectionId, String topic, LocalDateTime from, LocalDateTime to, Pageable pageable);
    // @AI-End r5T9w 20260909 Claude
}
