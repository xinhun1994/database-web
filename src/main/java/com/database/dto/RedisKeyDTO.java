package com.database.dto;

import lombok.Data;

@Data
public class RedisKeyDTO {
    private String key;
    private String type; // string, list, set, hash, zset
    private Long ttl; // 过期时间（秒，-1表示永不过期）
    private Long size; // 值的大小（根据类型不同含义不同）
}

