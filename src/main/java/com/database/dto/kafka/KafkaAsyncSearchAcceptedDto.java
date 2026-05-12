package com.database.dto.kafka;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class KafkaAsyncSearchAcceptedDto {
    private String taskId;
    private Long estimatedRecords;
}
