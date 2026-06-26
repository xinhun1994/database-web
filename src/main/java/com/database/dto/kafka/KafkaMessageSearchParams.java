package com.database.dto.kafka;

import lombok.Builder;
import lombok.Data;

/**
 * 消息搜索参数（同步与异步共用）。
 */
@Data
@Builder
public class KafkaMessageSearchParams {
    private long connectionId;
    private String topic;
    private Integer partition;
    private Long offsetFrom;
    private Long offsetTo;
    private Long startTime;
    private Long endTime;
    private String key;
    private String value;
    private int page;
    private int size;
    private int saslUserIndex;
}
