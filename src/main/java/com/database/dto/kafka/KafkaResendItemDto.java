package com.database.dto.kafka;

import lombok.Data;

@Data
public class KafkaResendItemDto {
    private String topic;
    private int partition;
    private long offset;
}
