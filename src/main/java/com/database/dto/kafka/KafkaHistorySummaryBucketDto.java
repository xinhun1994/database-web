package com.database.dto.kafka;

import lombok.Data;

@Data
public class KafkaHistorySummaryBucketDto {
    private String timeBucket;
    private double avgLag;
    private long totalConsumed;
    private long sampleCount;
}
