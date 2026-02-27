package com.database.service;

import com.database.dto.*;

public interface RedisService {
    /**
     * 获取key列表
     */
    RedisKeyListResponse getKeyList(RedisKeyListRequest request);
    
    /**
     * 获取key的值
     */
    RedisValueDTO getValue(RedisValueRequest request);
    
    /**
     * 更新key的值
     */
    void updateValue(RedisValueUpdateRequest request);
    
    /**
     * 删除key
     */
    void deleteKeys(RedisDeleteRequest request);
    
    /**
     * 清空database
     */
    void flushDatabase(RedisFlushRequest request);
    
    /**
     * 获取database的key总数
     */
    Long getDatabaseKeyCount(Long connectionId, Integer database);
    
    /**
     * 更新Hash字段的值
     */
    void updateHashField(RedisHashFieldUpdateRequest request);
    
    /**
     * 删除Hash字段
     */
    void deleteHashField(RedisHashFieldDeleteRequest request);
    
    /**
     * 反序列化Redis值
     */
    Object deserializeValue(RedisDeserializeRequest request);
}

