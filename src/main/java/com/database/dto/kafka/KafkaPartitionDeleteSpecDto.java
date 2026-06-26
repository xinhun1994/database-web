package com.database.dto.kafka;

import lombok.Data;

@Data
public class KafkaPartitionDeleteSpecDto {
    private int partition;
    /** 删除 offset 严格小于该值的所有记录（Kafka prefix delete） */
    private long beforeOffset;
}
