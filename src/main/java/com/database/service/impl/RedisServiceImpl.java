package com.database.service.impl;

import com.database.dto.*;
import com.database.enums.DatabaseType;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.RedisService;
import com.database.util.ConnectionManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisCluster;
import redis.clients.jedis.ScanParams;
import redis.clients.jedis.ScanResult;

import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class RedisServiceImpl implements RedisService {
    
    private final ConnectionConfigRepository repository;
    private final ConnectionManager connectionManager;
    
    @Override
    public RedisKeyListResponse getKeyList(RedisKeyListRequest request) {
        ConnectionConfig config = repository.findById(request.getConnectionId())
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        if (!DatabaseType.REDIS.getCode().equals(config.getDatabaseType())) {
            throw new RuntimeException("该连接不是Redis连接");
        }
        
        ConnectionDTO connectionDTO = convertToDTO(config);
        boolean isCluster = isClusterMode(connectionDTO);
        
        // 集群模式不支持select，database参数会被忽略
        if (isCluster && request.getDatabase() != null && request.getDatabase() != 0) {
            throw new RuntimeException("Redis集群模式不支持切换database，只能使用database 0");
        }
        
        if (isCluster) {
            return getKeyListFromCluster(connectionDTO, request);
        }
        
        Jedis jedis = null;
        
        try {
            jedis = connectionManager.getJedis(connectionDTO, request.getDatabase());
            
            // 获取key总数
            long totalKeys = jedis.dbSize();
            
            // 获取key列表
            List<RedisKeyDTO> keys = new ArrayList<>();
            String pattern = request.getPattern() != null && !request.getPattern().trim().isEmpty() 
                    ? request.getPattern() : "*";
            
            // 使用SCAN命令替代KEYS命令，避免阻塞
            int page = request.getPage() != null ? request.getPage() : 1;
            int size = request.getSize() != null ? request.getSize() : 20;
            int offset = (page - 1) * size;
            int limit = size;
            
            // 使用SCAN进行分页
            String cursor = "0";
            int scannedCount = 0;
            Set<String> keySet = new LinkedHashSet<>();
            
            // 扫描足够的key以满足分页需求
            ScanParams scanParams = new ScanParams().match(pattern).count(100);
            do {
                ScanResult<String> scanResult = jedis.scan(cursor, scanParams);
                cursor = scanResult.getCursor();
                keySet.addAll(scanResult.getResult());
                scannedCount += scanResult.getResult().size();
                
                // 如果已经扫描了足够多的key，可以提前退出
                if (keySet.size() >= offset + limit && scannedCount > totalKeys * 2) {
                    break;
                }
            } while (!"0".equals(cursor) && keySet.size() < offset + limit * 2);
            
            // 转换为列表并排序
            List<String> keyList = new ArrayList<>(keySet);
            Collections.sort(keyList);
            
            // 分页
            int start = Math.min(offset, keyList.size());
            int end = Math.min(offset + limit, keyList.size());
            List<String> pagedKeys = keyList.subList(start, end);
            
            // 获取每个key的详细信息
            for (String key : pagedKeys) {
                try {
                    if (!jedis.exists(key)) {
                        continue; // key可能已被删除
                    }
                    
                    RedisKeyDTO keyDTO = new RedisKeyDTO();
                    keyDTO.setKey(key);
                    keyDTO.setType(jedis.type(key));
                    keyDTO.setTtl(jedis.ttl(key));
                    
                    // 根据类型获取大小
                    String type = keyDTO.getType();
                    long keySize = 0;
                    switch (type.toUpperCase()) {
                        case "STRING":
                            String str = jedis.get(key);
                            keySize = str != null ? str.length() : 0;
                            break;
                        case "LIST":
                            keySize = jedis.llen(key);
                            break;
                        case "SET":
                            keySize = jedis.scard(key);
                            break;
                        case "HASH":
                            keySize = jedis.hlen(key);
                            break;
                        case "ZSET":
                            keySize = jedis.zcard(key);
                            break;
                    }
                    keyDTO.setSize(keySize);
                    
                    keys.add(keyDTO);
                } catch (Exception e) {
                    log.warn("获取key {} 的信息失败: {}", key, e.getMessage());
                }
            }
            
            RedisKeyListResponse response = new RedisKeyListResponse();
            response.setKeys(keys);
            response.setTotal((long) keyList.size());
            response.setDatabase(request.getDatabase());
            response.setKeyCount(totalKeys);
            
            return response;
        } catch (Exception e) {
            log.error("获取key列表失败", e);
            throw new RuntimeException("获取key列表失败: " + e.getMessage());
        } finally {
            if (jedis != null) {
                try {
                    jedis.close();
                } catch (Exception e) {
                    log.warn("关闭Jedis连接失败", e);
                }
            }
        }
    }
    
    @Override
    public RedisValueDTO getValue(RedisValueRequest request) {
        ConnectionConfig config = repository.findById(request.getConnectionId())
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        if (!DatabaseType.REDIS.getCode().equals(config.getDatabaseType())) {
            throw new RuntimeException("该连接不是Redis连接");
        }
        
        ConnectionDTO connectionDTO = convertToDTO(config);
        Jedis jedis = null;
        
        try {
            jedis = connectionManager.getJedis(connectionDTO, request.getDatabase());
            
            if (!jedis.exists(request.getKey())) {
                throw new RuntimeException("Key不存在: " + request.getKey());
            }
            
            String type = jedis.type(request.getKey());
            long ttl = jedis.ttl(request.getKey());
            
            RedisValueDTO valueDTO = new RedisValueDTO();
            valueDTO.setKey(request.getKey());
            valueDTO.setType(type);
            valueDTO.setTtl(ttl);
            
            // 根据类型获取值
            Object value = getValueByType(jedis, request.getKey(), type);
            valueDTO.setValue(value);
            
            // 设置大小
            long size = getSizeByType(jedis, request.getKey(), type);
            valueDTO.setSize(size);
            
            return valueDTO;
        } catch (Exception e) {
            log.error("获取key值失败", e);
            throw new RuntimeException("获取key值失败: " + e.getMessage());
        } finally {
            if (jedis != null) {
                try {
                    jedis.close();
                } catch (Exception e) {
                    log.warn("关闭Jedis连接失败", e);
                }
            }
        }
    }
    
    @Override
    public void updateValue(RedisValueUpdateRequest request) {
        ConnectionConfig config = repository.findById(request.getConnectionId())
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        if (!DatabaseType.REDIS.getCode().equals(config.getDatabaseType())) {
            throw new RuntimeException("该连接不是Redis连接");
        }
        
        ConnectionDTO connectionDTO = convertToDTO(config);
        Jedis jedis = null;
        
        try {
            jedis = connectionManager.getJedis(connectionDTO, request.getDatabase());
            
            String type = request.getType().toUpperCase();
            
            // 根据类型更新值
            switch (type) {
                case "STRING":
                    if (!(request.getValue() instanceof String)) {
                        throw new RuntimeException("String类型的值必须是字符串");
                    }
                    jedis.set(request.getKey(), (String) request.getValue());
                    break;
                case "LIST":
                    if (!(request.getValue() instanceof List)) {
                        throw new RuntimeException("List类型的值必须是列表");
                    }
                    @SuppressWarnings("unchecked")
                    List<String> listValue = (List<String>) request.getValue();
                    jedis.del(request.getKey()); // 删除旧值
                    if (!listValue.isEmpty()) {
                        jedis.rpush(request.getKey(), listValue.toArray(new String[0]));
                    }
                    break;
                case "SET":
                    if (!(request.getValue() instanceof List)) {
                        throw new RuntimeException("Set类型的值必须是列表");
                    }
                    @SuppressWarnings("unchecked")
                    List<String> setValue = (List<String>) request.getValue();
                    jedis.del(request.getKey()); // 删除旧值
                    if (!setValue.isEmpty()) {
                        jedis.sadd(request.getKey(), setValue.toArray(new String[0]));
                    }
                    break;
                case "HASH":
                    if (!(request.getValue() instanceof Map)) {
                        throw new RuntimeException("Hash类型的值必须是Map");
                    }
                    @SuppressWarnings("unchecked")
                    Map<String, String> hashValue = (Map<String, String>) request.getValue();
                    jedis.del(request.getKey()); // 删除旧值
                    if (!hashValue.isEmpty()) {
                        jedis.hset(request.getKey(), hashValue);
                    }
                    break;
                case "ZSET":
                    if (!(request.getValue() instanceof List)) {
                        throw new RuntimeException("ZSet类型的值必须是列表");
                    }
                    @SuppressWarnings("unchecked")
                    List<Map<String, Object>> zsetValue = (List<Map<String, Object>>) request.getValue();
                    jedis.del(request.getKey()); // 删除旧值
                    if (!zsetValue.isEmpty()) {
                        Map<String, Double> scoreMap = new HashMap<>();
                        for (Map<String, Object> item : zsetValue) {
                            String member = (String) item.get("member");
                            Object scoreObj = item.get("score");
                            double score = 0;
                            if (scoreObj instanceof Number) {
                                score = ((Number) scoreObj).doubleValue();
                            } else if (scoreObj instanceof String) {
                                try {
                                    score = Double.parseDouble((String) scoreObj);
                                } catch (NumberFormatException e) {
                                    throw new RuntimeException("Score必须是数字: " + scoreObj);
                                }
                            }
                            scoreMap.put(member, score);
                        }
                        jedis.zadd(request.getKey(), scoreMap);
                    }
                    break;
                default:
                    throw new RuntimeException("不支持的类型: " + type);
            }
            
            // 设置TTL
            if (request.getTtl() != null && request.getTtl() > 0) {
                jedis.expire(request.getKey(), request.getTtl().intValue());
            } else if (request.getTtl() != null && request.getTtl() == -1) {
                jedis.persist(request.getKey()); // 移除过期时间
            }
            
        } catch (Exception e) {
            log.error("更新key值失败", e);
            throw new RuntimeException("更新key值失败: " + e.getMessage());
        } finally {
            if (jedis != null) {
                try {
                    jedis.close();
                } catch (Exception e) {
                    log.warn("关闭Jedis连接失败", e);
                }
            }
        }
    }
    
    @Override
    public void deleteKeys(RedisDeleteRequest request) {
        ConnectionConfig config = repository.findById(request.getConnectionId())
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        if (!DatabaseType.REDIS.getCode().equals(config.getDatabaseType())) {
            throw new RuntimeException("该连接不是Redis连接");
        }
        
        ConnectionDTO connectionDTO = convertToDTO(config);
        Jedis jedis = null;
        
        try {
            jedis = connectionManager.getJedis(connectionDTO, request.getDatabase());
            
            if (request.getKeys() != null && !request.getKeys().isEmpty()) {
                jedis.del(request.getKeys().toArray(new String[0]));
            }
            
        } catch (Exception e) {
            log.error("删除key失败", e);
            throw new RuntimeException("删除key失败: " + e.getMessage());
        } finally {
            if (jedis != null) {
                try {
                    jedis.close();
                } catch (Exception e) {
                    log.warn("关闭Jedis连接失败", e);
                }
            }
        }
    }
    
    @Override
    public void flushDatabase(RedisFlushRequest request) {
        ConnectionConfig config = repository.findById(request.getConnectionId())
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        if (!DatabaseType.REDIS.getCode().equals(config.getDatabaseType())) {
            throw new RuntimeException("该连接不是Redis连接");
        }
        
        ConnectionDTO connectionDTO = convertToDTO(config);
        Jedis jedis = null;
        
        try {
            if (request.getDatabase() != null) {
                // 清空指定database
                jedis = connectionManager.getJedis(connectionDTO, request.getDatabase());
                jedis.flushDB();
            } else {
                // 清空所有database
                jedis = connectionManager.getJedis(connectionDTO, 0);
                jedis.flushAll();
            }
            
        } catch (Exception e) {
            log.error("清空database失败", e);
            throw new RuntimeException("清空database失败: " + e.getMessage());
        } finally {
            if (jedis != null) {
                try {
                    jedis.close();
                } catch (Exception e) {
                    log.warn("关闭Jedis连接失败", e);
                }
            }
        }
    }
    
    @Override
    public Long getDatabaseKeyCount(Long connectionId, Integer database) {
        ConnectionConfig config = repository.findById(connectionId)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        if (!DatabaseType.REDIS.getCode().equals(config.getDatabaseType())) {
            throw new RuntimeException("该连接不是Redis连接");
        }
        
        ConnectionDTO connectionDTO = convertToDTO(config);
        Jedis jedis = null;
        
        try {
            jedis = connectionManager.getJedis(connectionDTO, database);
            return jedis.dbSize();
        } catch (Exception e) {
            log.error("获取database key总数失败", e);
            throw new RuntimeException("获取database key总数失败: " + e.getMessage());
        } finally {
            if (jedis != null) {
                try {
                    jedis.close();
                } catch (Exception e) {
                    log.warn("关闭Jedis连接失败", e);
                }
            }
        }
    }
    
    /**
     * 根据类型获取值
     */
    private Object getValueByType(Jedis jedis, String key, String type) {
        switch (type.toUpperCase()) {
            case "STRING":
                return jedis.get(key);
            case "LIST":
                long listLen = jedis.llen(key);
                return jedis.lrange(key, 0, listLen - 1);
            case "SET":
                return new ArrayList<>(jedis.smembers(key));
            case "HASH":
                return jedis.hgetAll(key);
            case "ZSET":
                Set<redis.clients.jedis.Tuple> tuples = jedis.zrangeWithScores(key, 0, -1);
                List<Map<String, Object>> result = new ArrayList<>();
                for (redis.clients.jedis.Tuple tuple : tuples) {
                    Map<String, Object> item = new HashMap<>();
                    item.put("member", tuple.getElement());
                    item.put("score", tuple.getScore());
                    result.add(item);
                }
                return result;
            default:
                return null;
        }
    }
    
    /**
     * 根据类型获取大小
     */
    private long getSizeByType(Jedis jedis, String key, String type) {
        switch (type.toUpperCase()) {
            case "STRING":
                String str = jedis.get(key);
                return str != null ? str.length() : 0;
            case "LIST":
                return jedis.llen(key);
            case "SET":
                return jedis.scard(key);
            case "HASH":
                return jedis.hlen(key);
            case "ZSET":
                return jedis.zcard(key);
            default:
                return 0;
        }
    }
    
    /**
     * 转换ConnectionConfig为ConnectionDTO
     */
    private ConnectionDTO convertToDTO(ConnectionConfig config) {
        ConnectionDTO dto = new ConnectionDTO();
        dto.setId(config.getId());
        dto.setName(config.getName());
        dto.setDatabaseType(config.getDatabaseType());
        dto.setHost(config.getHost());
        dto.setPort(config.getPort());
        dto.setDatabase(config.getDatabase());
        dto.setUsername(config.getUsername());
        dto.setPassword(config.getPassword());
        dto.setSchema(config.getSchema());
        dto.setAutoCommit(config.getAutoCommit());
        
        // 解析dynamicParams
        if (config.getDynamicParams() != null) {
            try {
                Object dynamicParams = config.getDynamicParams();
                if (dynamicParams instanceof String) {
                    // 如果是JSON字符串，解析为Map
                    com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
                    @SuppressWarnings("unchecked")
                    Map<String, String> params = mapper.readValue((String) dynamicParams, Map.class);
                    dto.setDynamicParams(params);
                } else if (dynamicParams instanceof Map) {
                    @SuppressWarnings("unchecked")
                    Map<String, String> params = (Map<String, String>) dynamicParams;
                    dto.setDynamicParams(params);
                }
            } catch (Exception e) {
                log.warn("解析dynamicParams失败", e);
            }
        }
        
        return dto;
    }
    
    /**
     * 检查是否为Redis集群模式
     */
    private boolean isClusterMode(ConnectionDTO dto) {
        if (dto.getDynamicParams() != null && dto.getDynamicParams() instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, String> params = (Map<String, String>) dto.getDynamicParams();
            return "true".equals(params.get("redisClusterMode"));
        }
        return false;
    }
    
    /**
     * 从集群获取key列表
     */
    private RedisKeyListResponse getKeyListFromCluster(ConnectionDTO connectionDTO, RedisKeyListRequest request) {
        JedisCluster cluster = null;
        
        try {
            cluster = connectionManager.getJedisCluster(connectionDTO);
            
            // 集群模式下获取key总数（需要遍历所有节点）
            String pattern = request.getPattern() != null && !request.getPattern().trim().isEmpty() 
                    ? request.getPattern() : "*";
            
            // 使用SCAN遍历所有节点
            ScanParams scanParams = new ScanParams().match(pattern).count(100);
            String cursor = "0";
            Set<String> keySet = new LinkedHashSet<>();
            
            // 集群模式下，需要遍历所有节点
            // 这里简化处理，只扫描主节点
            do {
                ScanResult<String> scanResult = cluster.scan(cursor, scanParams);
                cursor = scanResult.getCursor();
                keySet.addAll(scanResult.getResult());
            } while (!"0".equals(cursor));
            
            long totalKeys = keySet.size();
            
            // 转换为列表并排序
            List<String> keyList = new ArrayList<>(keySet);
            Collections.sort(keyList);
            
            // 分页
            int page = request.getPage() != null ? request.getPage() : 1;
            int size = request.getSize() != null ? request.getSize() : 20;
            int offset = (page - 1) * size;
            int start = Math.min(offset, keyList.size());
            int end = Math.min(offset + size, keyList.size());
            List<String> pagedKeys = keyList.subList(start, end);
            
            // 获取每个key的详细信息
            List<RedisKeyDTO> keys = new ArrayList<>();
            for (String key : pagedKeys) {
                try {
                    if (!cluster.exists(key)) {
                        continue;
                    }
                    
                    RedisKeyDTO keyDTO = new RedisKeyDTO();
                    keyDTO.setKey(key);
                    keyDTO.setType(cluster.type(key));
                    keyDTO.setTtl(cluster.ttl(key));
                    
                    // 根据类型获取大小
                    String type = keyDTO.getType();
                    long keySize = 0;
                    switch (type.toUpperCase()) {
                        case "STRING":
                            String str = cluster.get(key);
                            keySize = str != null ? str.getBytes().length : 0;
                            break;
                        case "LIST":
                            keySize = cluster.llen(key);
                            break;
                        case "SET":
                            keySize = cluster.scard(key);
                            break;
                        case "ZSET":
                            keySize = cluster.zcard(key);
                            break;
                        case "HASH":
                            keySize = cluster.hlen(key);
                            break;
                        default:
                            keySize = 0;
                    }
                    keyDTO.setSize(keySize);
                    
                    keys.add(keyDTO);
                } catch (Exception e) {
                    log.warn("获取key信息失败: " + key, e);
                }
            }
            
            RedisKeyListResponse response = new RedisKeyListResponse();
            response.setKeys(keys);
            response.setTotal((long) keyList.size());
            response.setDatabase(0); // 集群模式只支持database 0
            response.setKeyCount(totalKeys);
            
            return response;
        } catch (Exception e) {
            log.error("获取Redis集群key列表失败", e);
            throw new RuntimeException("获取key列表失败: " + e.getMessage());
        } finally {
            // JedisCluster不需要手动关闭，连接池会自动管理
        }
    }
}

