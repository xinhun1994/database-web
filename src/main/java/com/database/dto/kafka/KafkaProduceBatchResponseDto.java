package com.database.dto.kafka;

import lombok.Data;

import java.util.List;

@Data
public class KafkaProduceBatchResponseDto {
    private int sent;
    private List<KafkaProduceResultItemDto> results;
}
