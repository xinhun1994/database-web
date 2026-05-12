package com.database.model;

import lombok.Data;

import javax.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "kafka_consume_history")
@Data
public class KafkaConsumeHistory {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "connection_id", nullable = false)
    private Long connectionId;

    @Column(name = "consumer_group_id", nullable = false, length = 255)
    private String consumerGroupId;

    @Column(nullable = false, length = 255)
    private String topic;

    @Column(name = "partition_num")
    private Integer partitionNum;

    @Column(name = "consumed_messages")
    private Integer consumedMessages = 0;

    @Column(name = "current_offset")
    private Long currentOffset;

    @Column(name = "end_offset")
    private Long endOffset;

    private Long lag = 0L;

    @Column(name = "recorded_at")
    private LocalDateTime recordedAt;

    @PrePersist
    protected void onCreate() {
        if (recordedAt == null) {
            recordedAt = LocalDateTime.now();
        }
    }
}
