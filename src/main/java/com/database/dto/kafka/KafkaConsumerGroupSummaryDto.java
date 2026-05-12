package com.database.dto.kafka;

import lombok.Data;

import java.util.List;

@Data
public class KafkaConsumerGroupSummaryDto {
    private String groupId;
    private String state;
    private int members;
    private List<String> topics;
}
