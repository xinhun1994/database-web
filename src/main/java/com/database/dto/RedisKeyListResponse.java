package com.database.dto;

import lombok.Data;
import java.util.List;

@Data
public class RedisKeyListResponse {
    private List<RedisKeyDTO> keys;
    private Long total;
    private Integer database;
    private Long keyCount; // 当前database的key总数
}

