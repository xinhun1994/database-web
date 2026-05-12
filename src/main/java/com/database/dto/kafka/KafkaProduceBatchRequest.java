package com.database.dto.kafka;

import lombok.Data;

import java.util.List;

@Data
public class KafkaProduceBatchRequest {
    private List<KafkaProduceMessageItemDto> messages;
    private Integer saslUserIndex;
}
