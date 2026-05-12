package com.database.dto.kafka;

import lombok.Data;

@Data
public class KafkaTopicRequest {
    private String topicName;
    private Integer partitions = 6;
    private Short replicationFactor = 1;
    private String cleanupPolicy = "delete";
    private Long retentionMs = 604800000L;
    private Integer maxMessageBytes = 1048576;
    private String compressionType = "none";
}
