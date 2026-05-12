package com.database.dto.kafka;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Data
public class KafkaTopicInfoDto {
    private String name;
    private int partitions;
    private int replicationFactor;
    private Map<Integer, List<Integer>> partitionReplicas = new LinkedHashMap<>();
    private Map<String, String> configs = new LinkedHashMap<>();
    private int configCount;
    private long sizeInBytes;
    private LocalDateTime createTime;
}
