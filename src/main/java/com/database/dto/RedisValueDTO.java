package com.database.dto;

import lombok.Data;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Data
public class RedisValueDTO {
    private String key;
    private String type; // string, list, set, hash, zset
    private Object value; // 根据类型不同结构不同
    private Long ttl; // 过期时间（秒，-1表示永不过期）
    private Long size; // 值的大小
    
    // 辅助方法：根据类型获取值
    public String getStringValue() {
        return value instanceof String ? (String) value : null;
    }
    
    public List<String> getListValue() {
        return value instanceof List ? (List<String>) value : null;
    }
    
    public Set<String> getSetValue() {
        return value instanceof Set ? (Set<String>) value : null;
    }
    
    public Map<String, String> getHashValue() {
        return value instanceof Map ? (Map<String, String>) value : null;
    }
    
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> getZSetValue() {
        return value instanceof List ? (List<Map<String, Object>>) value : null;
    }
}

