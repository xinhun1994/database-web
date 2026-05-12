package com.database.dto.kafka;

import lombok.Data;

@Data
public class KafkaProduceResultItemDto {
    private int partition;
    private long offset;
    private String status;
    private String errorMessage;
}
