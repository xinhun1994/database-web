package com.database.model;

import lombok.Data;

import javax.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "kafka_message_audit")
@Data
public class KafkaMessageAudit {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "connection_id", nullable = false)
    private Long connectionId;

    @Column(nullable = false, length = 255)
    private String topic;

    @Column(name = "partition_num", nullable = false)
    private Integer partitionNum;

    // @AI-Begin a3K9m 20260512 @@Qoder
    @Column(name = "kafka_offset", nullable = false)
    private Long offset;
    // @AI-End z8Q2p 20260512 @@Qoder

    @Column(name = "message_key", length = 512)
    private String messageKey;

    @Column(name = "message_value", columnDefinition = "TEXT")
    private String messageValue;

    @Column(columnDefinition = "TEXT")
    private String headers;

    @Column(name = "deleted_by", length = 100)
    private String deletedBy;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @Column(length = 500)
    private String reason;

    @PrePersist
    protected void onCreate() {
        if (deletedAt == null) {
            deletedAt = LocalDateTime.now();
        }
    }
}
