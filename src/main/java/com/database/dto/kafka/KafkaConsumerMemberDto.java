package com.database.dto.kafka;

import lombok.Data;

import java.util.List;

@Data
public class KafkaConsumerMemberDto {
    private String memberId;
    private String clientId;
    private String host;
    private List<String> assignments;
}
