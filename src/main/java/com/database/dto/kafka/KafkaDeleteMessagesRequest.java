package com.database.dto.kafka;

import lombok.Data;

import java.util.List;

@Data
public class KafkaDeleteMessagesRequest {
    private List<KafkaPartitionDeleteSpecDto> partitions;
    private String reason;
    // @AI-Begin q3W8n 20260512 @@Qoder
    /** 多 SASL 用户时的下标，缺省为 0 */
    private Integer saslUserIndex;
    // @AI-End q3W8n 20260512 @@Qoder
}
