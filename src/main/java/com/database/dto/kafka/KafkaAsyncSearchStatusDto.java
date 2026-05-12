package com.database.dto.kafka;

import lombok.Data;

@Data
public class KafkaAsyncSearchStatusDto {
    private String status;
    private KafkaMessageSearchPageDto result;
    private String errorMessage;
}
