package com.database.dto.kafka;

import lombok.Data;

import java.util.List;

@Data
public class KafkaResendBatchRequest {
    private List<KafkaResendItemDto> messages;
    private Integer saslUserIndex;
}
