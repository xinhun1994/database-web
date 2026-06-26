package com.database.controller;

import com.database.annotation.Audited;
import com.database.annotation.RequireResourceAccess;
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
// @AI-Begin Be1Ct 20260625 Claude
// 类级资源授权：各方法入参均含 connectionId，默认 READ；写操作方法另声明 WRITE
@RequireResourceAccess(permission = "READ")
// @AI-End Be1Ct 20260625 Claude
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
    // @AI-Begin Be2Ct 20260625 Claude
    @RequireResourceAccess(permission = "WRITE")
    // @AI-End Be2Ct 20260625 Claude
    // @AI-Begin Rq4Xx 20260626 Claude
    @Audited(action = "REDIS_WRITE")
    // @AI-End Rq4Xx 20260626 Claude
    public Result<Void> updateValue(@Valid @RequestBody RedisValueUpdateRequest request) {
        redisService.updateValue(request);
        return Result.success(null);
    }
    
    /**
     * 删除key
     */
    @DeleteMapping("/keys")
    @RequireRole({"ADMIN", "EXECUTE"})
    // @AI-Begin Be3Ct 20260625 Claude
    @RequireResourceAccess(permission = "WRITE")
    // @AI-End Be3Ct 20260625 Claude
    // @AI-Begin Rq5Xx 20260626 Claude
    @Audited(action = "REDIS_WRITE")
    // @AI-End Rq5Xx 20260626 Claude
    public Result<Void> deleteKeys(@Valid @RequestBody RedisDeleteRequest request) {
        redisService.deleteKeys(request);
        return Result.success(null);
    }
    
    /**
     * 清空database
     */
    @PostMapping("/flush")
    @RequireRole({"ADMIN"})
    // @AI-Begin Be4Ct 20260625 Claude
    @RequireResourceAccess(permission = "WRITE")
    // @AI-End Be4Ct 20260625 Claude
    // @AI-Begin Rq6Xx 20260626 Claude
    @Audited(action = "REDIS_WRITE")
    // @AI-End Rq6Xx 20260626 Claude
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
    // @AI-Begin Be5Ct 20260625 Claude
    @RequireResourceAccess(permission = "WRITE")
    // @AI-End Be5Ct 20260625 Claude
    // @AI-Begin Rq7Xx 20260626 Claude
    @Audited(action = "REDIS_WRITE")
    // @AI-End Rq7Xx 20260626 Claude
    public Result<Void> updateHashField(@Valid @RequestBody RedisHashFieldUpdateRequest request) {
        redisService.updateHashField(request);
        return Result.success(null);
    }
    
    /**
     * 删除Hash字段
     */
    @DeleteMapping("/hash/field")
    @RequireRole({"ADMIN", "EXECUTE"})
    // @AI-Begin Be6Ct 20260625 Claude
    @RequireResourceAccess(permission = "WRITE")
    // @AI-End Be6Ct 20260625 Claude
    // @AI-Begin Rq8Xx 20260626 Claude
    @Audited(action = "REDIS_WRITE")
    // @AI-End Rq8Xx 20260626 Claude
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

