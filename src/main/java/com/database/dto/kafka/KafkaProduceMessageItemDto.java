package com.database.dto.kafka;

import lombok.Data;

import java.util.List;

@Data
public class KafkaProduceMessageItemDto {
    private Integer partition;
    private String key;
    private String value;
    private String valueType;
}
