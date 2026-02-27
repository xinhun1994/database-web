package com.database.controller;

import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.dto.*;
import com.database.service.RedisService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;

@RestController
@RequestMapping("/api/redis")
@RequiredArgsConstructor
public class RedisController {
    
    private final RedisService redisService;
    
    /**
     * 获取key列表
     */
    @GetMapping("/keys")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<RedisKeyListResponse> getKeys(@Valid RedisKeyListRequest request) {
        return Result.success(redisService.getKeyList(request));
    }
    
    /**
     * 获取key的值
     */
    @GetMapping("/value")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<RedisValueDTO> getValue(@Valid RedisValueRequest request) {
        return Result.success(redisService.getValue(request));
    }
    
    /**
     * 更新key的值
     */
    @PutMapping("/value")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<Void> updateValue(@Valid @RequestBody RedisValueUpdateRequest request) {
        redisService.updateValue(request);
        return Result.success(null);
    }
    
    /**
     * 删除key
     */
    @DeleteMapping("/keys")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<Void> deleteKeys(@Valid @RequestBody RedisDeleteRequest request) {
        redisService.deleteKeys(request);
        return Result.success(null);
    }
    
    /**
     * 清空database
     */
    @PostMapping("/flush")
    @RequireRole({"ADMIN"})
    public Result<Void> flushDatabase(@Valid @RequestBody RedisFlushRequest request) {
        redisService.flushDatabase(request);
        return Result.success(null);
    }
    
    /**
     * 获取database的key总数
     */
    @GetMapping("/database/count")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<Long> getDatabaseKeyCount(@RequestParam Long connectionId, 
                                            @RequestParam Integer database) {
        return Result.success(redisService.getDatabaseKeyCount(connectionId, database));
    }
    
    /**
     * 更新Hash字段的值
     */
    @PutMapping("/hash/field")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<Void> updateHashField(@Valid @RequestBody RedisHashFieldUpdateRequest request) {
        redisService.updateHashField(request);
        return Result.success(null);
    }
    
    /**
     * 删除Hash字段
     */
    @DeleteMapping("/hash/field")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<Void> deleteHashField(@Valid @RequestBody RedisHashFieldDeleteRequest request) {
        redisService.deleteHashField(request);
        return Result.success(null);
    }
    
    /**
     * 反序列化Redis值
     */
    @PostMapping("/deserialize")
    @RequireRole({"ADMIN", "EXECUTE", "QUERY"})
    public Result<Object> deserializeValue(@Valid @RequestBody RedisDeserializeRequest request) {
        return Result.success(redisService.deserializeValue(request));
    }
}

