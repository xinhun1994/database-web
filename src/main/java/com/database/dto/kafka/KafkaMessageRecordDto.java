package com.database.dto.kafka;

import lombok.Data;

import java.util.Map;

@Data
public class KafkaMessageRecordDto {
    private int partition;
    private long offset;
    private long timestamp;
    private String timestampType;
    private String key;
    private String value;
    private Map<String, String> headers;
    private int size;
}
