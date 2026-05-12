package com.database.dto.kafka;

import lombok.Data;

@Data
public class KafkaPartitionLagDto {
    private String topic;
    private int partition;
    private long currentOffset;
    private long endOffset;
    private long lag;
    private String lagStatus;
}
