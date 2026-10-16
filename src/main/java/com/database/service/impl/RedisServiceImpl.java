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
// @AI-Begin Q7mR2 20260921 Claude Code
import redis.clients.jedis.JedisPool;
// @AI-End Q7mR2 20260921 Claude Code
import redis.clients.jedis.ScanParams;
import redis.clients.jedis.ScanResult;

import java.util.*;
// @AI-Begin W2eT8 20260921 Claude Code
import java.nio.charset.StandardCharsets;
import java.util.function.Function;
// @AI-End W2eT8 20260921 Claude Code

@Service
@RequiredArgsConstructor
@Slf4j
public class RedisServiceImpl implements RedisService {
    
    private final ConnectionConfigRepository repository;
    private final ConnectionManager connectionManager;
    
    @Override
    public RedisKeyListResponse getKeyList(RedisKeyListRequest request) {
        ConnectionConfig config = repository.findById(Objects.requireNonNull(request.getConnectionId(), "connectionId"))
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
        ConnectionConfig config = repository.findById(Objects.requireNonNull(request.getConnectionId(), "connectionId"))
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        if (!DatabaseType.REDIS.getCode().equals(config.getDatabaseType())) {
            throw new RuntimeException("该连接不是Redis连接");
        }
        
        ConnectionDTO connectionDTO = convertToDTO(config);
        Jedis jedis = null;
        
        try {
            // @AI-Begin V3kP8 20260921 Claude Code
            // 集群经 JedisCluster 自动路由，单机走连接池；经适配层统一，复用同一读取逻辑
            RedisSingleKeyCommands commands = isClusterMode(connectionDTO)
                    ? adapt(connectionManager.getJedisCluster(connectionDTO))
                    : adapt(jedis = connectionManager.getJedis(connectionDTO, request.getDatabase()));
            return buildValueDTO(commands, request);
            // @AI-End V3kP8 20260921 Claude Code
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
        ConnectionConfig config = repository.findById(Objects.requireNonNull(request.getConnectionId(), "connectionId"))
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        if (!DatabaseType.REDIS.getCode().equals(config.getDatabaseType())) {
            throw new RuntimeException("该连接不是Redis连接");
        }
        
        ConnectionDTO connectionDTO = convertToDTO(config);
        Jedis jedis = null;
        
        try {
            // @AI-Begin Z2fG9 20260921 Claude Code
            // 集群/单机统一经适配接口写入：集群经 JedisCluster 自动路由，单机走连接池
            RedisSingleKeyCommands commands = isClusterMode(connectionDTO)
                    ? adapt(connectionManager.getJedisCluster(connectionDTO))
                    : adapt(jedis = connectionManager.getJedis(connectionDTO, request.getDatabase()));
            applyValueUpdate(commands, request);
            // @AI-End Z2fG9 20260921 Claude Code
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

    // @AI-Begin A8cK1 20260921 Claude Code
    /**
     * 按适配接口执行值更新（单机 Jedis 与集群 JedisCluster 通用）。
     * 注意：del+重写 两步非原子，与原有单机实现行为一致。
     */
    private void applyValueUpdate(RedisSingleKeyCommands commands, RedisValueUpdateRequest request) {
        String type = request.getType().toUpperCase();

        // 根据类型更新值
        switch (type) {
            case "STRING":
                if (!(request.getValue() instanceof String)) {
                    throw new RuntimeException("String类型的值必须是字符串");
                }
                commands.set(request.getKey(), (String) request.getValue());
                break;
            case "LIST":
                if (!(request.getValue() instanceof List)) {
                    throw new RuntimeException("List类型的值必须是列表");
                }
                @SuppressWarnings("unchecked")
                List<String> listValue = (List<String>) request.getValue();
                commands.del(request.getKey()); // 删除旧值
                if (!listValue.isEmpty()) {
                    commands.rpush(request.getKey(), listValue.toArray(new String[0]));
                }
                break;
            case "SET":
                if (!(request.getValue() instanceof List)) {
                    throw new RuntimeException("Set类型的值必须是列表");
                }
                @SuppressWarnings("unchecked")
                List<String> setValue = (List<String>) request.getValue();
                commands.del(request.getKey()); // 删除旧值
                if (!setValue.isEmpty()) {
                    commands.sadd(request.getKey(), setValue.toArray(new String[0]));
                }
                break;
            case "HASH":
                if (!(request.getValue() instanceof Map)) {
                    throw new RuntimeException("Hash类型的值必须是Map");
                }
                @SuppressWarnings("unchecked")
                Map<String, String> hashValue = (Map<String, String>) request.getValue();
                commands.del(request.getKey()); // 删除旧值
                if (!hashValue.isEmpty()) {
                    commands.hset(request.getKey(), hashValue);
                }
                break;
            case "ZSET":
                if (!(request.getValue() instanceof List)) {
                    throw new RuntimeException("ZSet类型的值必须是列表");
                }
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> zsetValue = (List<Map<String, Object>>) request.getValue();
                commands.del(request.getKey()); // 删除旧值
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
                    commands.zadd(request.getKey(), scoreMap);
                }
                break;
            default:
                throw new RuntimeException("不支持的类型: " + type);
        }

        // 设置TTL
        if (request.getTtl() != null && request.getTtl() > 0) {
            commands.expire(request.getKey(), request.getTtl().longValue());
        } else if (request.getTtl() != null && request.getTtl() == -1) {
            commands.persist(request.getKey()); // 移除过期时间
        }
    }
    // @AI-End A8cK1 20260921 Claude Code
    
    @Override
    public void deleteKeys(RedisDeleteRequest request) {
        ConnectionConfig config = repository.findById(Objects.requireNonNull(request.getConnectionId(), "connectionId"))
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        if (!DatabaseType.REDIS.getCode().equals(config.getDatabaseType())) {
            throw new RuntimeException("该连接不是Redis连接");
        }
        
        ConnectionDTO connectionDTO = convertToDTO(config);
        Jedis jedis = null;
        
        try {
            // @AI-Begin B5mN4 20260921 Claude Code
            if (isClusterMode(connectionDTO)) {
                // 集群多 key 一次 del 跨 slot 会被客户端拒绝（CROSSSLOT），必须逐 key 删除
                if (request.getKeys() != null && !request.getKeys().isEmpty()) {
                    JedisCluster cluster = connectionManager.getJedisCluster(connectionDTO);
                    for (String key : request.getKeys()) {
                        cluster.del(key);
                    }
                }
                return;
            }
            // @AI-End B5mN4 20260921 Claude Code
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
        ConnectionConfig config = repository.findById(Objects.requireNonNull(request.getConnectionId(), "connectionId"))
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        if (!DatabaseType.REDIS.getCode().equals(config.getDatabaseType())) {
            throw new RuntimeException("该连接不是Redis连接");
        }
        
        ConnectionDTO connectionDTO = convertToDTO(config);
        Jedis jedis = null;
        
        try {
            // @AI-Begin C1pQ6 20260921 Claude Code
            if (isClusterMode(connectionDTO)) {
                // 集群只有 db0，拒绝按非 0 db 清空，避免用户误以为只清了局部数据
                if (request.getDatabase() != null && request.getDatabase() != 0) {
                    throw new RuntimeException("Redis集群模式只支持清空整个集群（database 0）");
                }
                // @AI-Begin x7Nk3 20260929 Claude Code
                // 破坏性操作改走严格版：逐 master best-effort 尝试并聚合失败节点，避免部分失败被当成功
                flushAllClusterMastersStrict(connectionManager.getJedisCluster(connectionDTO));
                // @AI-End x7Nk3 20260929 Claude Code
                return;
            }
            // @AI-End C1pQ6 20260921 Claude Code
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
        ConnectionConfig config = repository.findById(Objects.requireNonNull(connectionId, "connectionId"))
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        if (!DatabaseType.REDIS.getCode().equals(config.getDatabaseType())) {
            throw new RuntimeException("该连接不是Redis连接");
        }
        
        ConnectionDTO connectionDTO = convertToDTO(config);
        Jedis jedis = null;
        
        try {
            // @AI-Begin D7sR0 20260921 Claude Code
            if (isClusterMode(connectionDTO)) {
                // 前端会对 db0-15 逐一调用本接口，集群只有 db0，统一返回全集群 key 总数，不报错；
                // JedisCluster 无 dbSize，对各 master 节点 dbSize 求和（replica 数据重复，必须跳过）
                long total = 0;
                for (Long size : forEachClusterMaster(connectionManager.getJedisCluster(connectionDTO), Jedis::dbSize)) {
                    total += size;
                }
                return total;
            }
            // @AI-End D7sR0 20260921 Claude Code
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
    
    // @AI-Begin X4jB7 20260921 Claude Code
    /**
     * 按适配接口读取 key 详情（单机 Jedis 与集群 JedisCluster 通用）
     */
    private RedisValueDTO buildValueDTO(RedisSingleKeyCommands commands, RedisValueRequest request) {
        if (!commands.exists(request.getKey())) {
            throw new RuntimeException("Key不存在: " + request.getKey());
        }

        String type = commands.type(request.getKey());
        long ttl = commands.ttl(request.getKey());

        RedisValueDTO valueDTO = new RedisValueDTO();
        valueDTO.setKey(request.getKey());
        valueDTO.setType(type);
        valueDTO.setTtl(ttl);

        // 根据类型获取值
        valueDTO.setValue(getValueByType(commands, request.getKey(), type));
        // 设置大小
        valueDTO.setSize(getSizeByType(commands, request.getKey(), type));

        return valueDTO;
    }

    /**
     * 根据类型获取值（参数为单 key 命令适配接口，单机/集群实现均可传入）
     */
    private Object getValueByType(RedisSingleKeyCommands commands, String key, String type) {
        switch (type.toUpperCase()) {
            case "STRING":
                return commands.get(key);
            case "LIST":
                long listLen = commands.llen(key);
                return commands.lrange(key, 0, listLen - 1);
            case "SET":
                return new ArrayList<>(commands.smembers(key));
            case "HASH":
                return commands.hgetAll(key);
            case "ZSET":
                Set<redis.clients.jedis.Tuple> tuples = commands.zrangeWithScores(key, 0, -1);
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
     * 根据类型获取大小（参数为单 key 命令适配接口，单机/集群实现均可传入）
     */
    private long getSizeByType(RedisSingleKeyCommands commands, String key, String type) {
        switch (type.toUpperCase()) {
            case "STRING":
                String str = commands.get(key);
                return str != null ? str.length() : 0;
            case "LIST":
                return commands.llen(key);
            case "SET":
                return commands.scard(key);
            case "HASH":
                return commands.hlen(key);
            case "ZSET":
                return commands.zcard(key);
            default:
                return 0;
        }
    }
    // @AI-End X4jB7 20260921 Claude Code
    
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
            Set<String> keySet = new LinkedHashSet<>();

            // @AI-Begin E3tU8 20260921 Claude Code
            // JedisCluster.scan 要求 MATCH pattern 含 hash-tag {}（且只扫单个节点），普通 pattern 直接被拒；
            // 改为逐 master 节点本地 SCAN 后汇总，覆盖全集群（replica 与 master 数据重复，必须跳过）
            for (Set<String> nodeKeys : forEachClusterMaster(cluster, node -> scanNodeKeys(node, scanParams))) {
                keySet.addAll(nodeKeys);
            }
            // @AI-End E3tU8 20260921 Claude Code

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

    // @AI-Begin m5Tp8 20260929 Claude Code
    /**
     * 集群节点主从角色。UNKNOWN 表示 INFO 不可达/异常/无 role 行，无法确认角色，
     * 必须与“确认为 replica”区分开：破坏性清库不能把无法验证的节点静默跳过。
     */
    private enum ClusterNodeRole {
        MASTER, REPLICA, UNKNOWN
    }

    // @AI-End m5Tp8 20260929 Claude Code

    // @AI-Begin v8Kq2 20260929 Claude Code
    /**
     * 对集群所有 master 执行 flushAll 的严格版本。
     * 清库是破坏性操作：先快照节点，拓扑为空或没有可确认 master 时直接失败闭合；replica 跳过，
     * 角色无法确认的节点失败闭合上报，master 的 flushAll 出错也聚合；全部清空后再对刷新拓扑中的
     * 当前 master 做后置空校验。任一节点未清空或无法验证即抛出，绝不静默报成功。
     */
    private void flushAllClusterMastersStrict(JedisCluster cluster) {
        Map<String, JedisPool> nodes = cluster.getClusterNodes();
        List<String> failures = new ArrayList<>();
        int flushedMasters = 0;
        for (Map.Entry<String, JedisPool> entry : nodes.entrySet()) {
            try (Jedis node = entry.getValue().getResource()) {
                ClusterNodeRole role = clusterNodeRole(node);
                if (role == ClusterNodeRole.REPLICA) {
                    continue;
                }
                if (role == ClusterNodeRole.UNKNOWN) {
                    failures.add(sanitizeForLog(entry.getKey()) + "(不可达或无法确认主从角色，未执行清库)");
                    continue;
                }
                node.flushAll();
                flushedMasters++;
            } catch (Exception e) {
                failures.add(sanitizeForLog(entry.getKey()) + "(" + sanitizeForLog(e.getMessage()) + ")");
            }
        }
        if (nodes.isEmpty()) {
            failures.add("集群拓扑为空（所有种子节点不可达或节点配置无法解析），未对任何节点执行清库");
        } else if (flushedMasters == 0 && failures.isEmpty()) {
            failures.add("集群中没有可确认的 master 节点，未对任何节点执行清库");
        } else if (failures.isEmpty()) {
            verifyMastersEmptyAfterFlush(cluster, failures);
        }
        if (!failures.isEmpty()) {
            throw new RuntimeException("清库部分失败，以下节点未清空或无法验证："
                    + String.join("、", failures) + "，请在节点恢复后重试");
        }
    }

    /**
     * 清库后重新获取拓扑并验证每个当前 master 均已为空。
     * 闭合“先判 replica、随后故障切换被提升为 master”的判定/操作竞态：带旧数据晋升的新主
     * dbsize 大于 0 会被识别，把假成功变为明确失败，提示节点稳定后重试。
     */
    private void verifyMastersEmptyAfterFlush(JedisCluster cluster, List<String> failures) {
        for (Map.Entry<String, JedisPool> entry : cluster.getClusterNodes().entrySet()) {
            try (Jedis node = entry.getValue().getResource()) {
                ClusterNodeRole role = clusterNodeRole(node);
                if (role == ClusterNodeRole.REPLICA) {
                    continue;
                }
                if (role == ClusterNodeRole.UNKNOWN) {
                    failures.add(sanitizeForLog(entry.getKey()) + "(清库后无法确认角色，结果不可验证)");
                    continue;
                }
                long remaining = node.dbSize();
                if (remaining > 0) {
                    failures.add(sanitizeForLog(entry.getKey()) + "(清库后仍有 " + remaining
                            + " 个 key，可能清库期间发生主从切换)");
                }
            } catch (Exception e) {
                failures.add(sanitizeForLog(entry.getKey()) + "(清库后验证失败:"
                        + sanitizeForLog(e.getMessage()) + ")");
            }
        }
    }

    /** 净化进入聚合错误与日志的外部文本：回车换行替换为空格，防止 CR/LF 注入伪造日志行。 */
    private static String sanitizeForLog(String s) {
        return s == null ? "" : s.replace('\r', ' ').replace('\n', ' ');
    }
    // @AI-End v8Kq2 20260929 Claude Code

    // @AI-Begin c5Rw9 20260929 Claude Code
    /**
     * 判定节点主从角色。INFO 抛异常、返回 null 或找不到 role: 行时返回 UNKNOWN，
     * 不再与 replica 混为一谈，供严格清库失败闭合使用。
     */
    private ClusterNodeRole clusterNodeRole(Jedis node) {
        String info;
        try {
            info = node.info("replication");
        } catch (RuntimeException e) {
            return ClusterNodeRole.UNKNOWN;
        }
        if (info == null) {
            return ClusterNodeRole.UNKNOWN;
        }
        for (String line : info.split("\\r?\\n")) {
            if (line.startsWith("role:")) {
                return "role:master".equals(line.trim())
                        ? ClusterNodeRole.MASTER : ClusterNodeRole.REPLICA;
            }
        }
        return ClusterNodeRole.UNKNOWN;
    }
    // @AI-End c5Rw9 20260929 Claude Code

    // @AI-Begin h3Qw8 20260929 Claude Code
    /**
     * 遍历集群所有 master 节点执行操作并收集结果，失败闭合。
     * getClusterNodes() 同时包含 master 与 replica，replica 数据与 master 重复，统计/扫描前必须过滤；
     * 任一节点不可达、主从角色无法确认或操作抛错都收集到 failures 末尾聚合抛出，
     * 绝不 warn 后静默跳过，避免 key 数统计偏少或 key 列表残缺被当成完整结果。
     */
    private <T> List<T> forEachClusterMaster(JedisCluster cluster, Function<Jedis, T> action) {
        List<T> results = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        for (Map.Entry<String, JedisPool> entry : cluster.getClusterNodes().entrySet()) {
            try (Jedis node = entry.getValue().getResource()) {
                ClusterNodeRole role = clusterNodeRole(node);
                if (role == ClusterNodeRole.REPLICA) {
                    continue;
                }
                if (role == ClusterNodeRole.UNKNOWN) {
                    failures.add(sanitizeForLog(entry.getKey()) + "(无法确认主从角色，结果不完整)");
                    continue;
                }
                results.add(action.apply(node));
            } catch (Exception e) {
                failures.add(sanitizeForLog(entry.getKey()) + "(" + sanitizeForLog(e.getMessage()) + ")");
            }
        }
        if (cluster.getClusterNodes().isEmpty()) {
            failures.add("集群拓扑为空（所有种子节点不可达或节点配置无法解析），未访问任何节点");
        }
        if (!failures.isEmpty()) {
            throw new RuntimeException("部分集群节点访问失败，结果不完整：" + String.join("、", failures));
        }
        return results;
    }
    // @AI-End h3Qw8 20260929 Claude Code

    // @AI-Begin F9vW2 20260921 Claude Code
    /**
     * 在单个集群节点上执行完整 SCAN（节点级 SCAN 无 hash-tag 限制）
     */
    private Set<String> scanNodeKeys(Jedis node, ScanParams scanParams) {
        Set<String> keys = new LinkedHashSet<>();
        String cursor = ScanParams.SCAN_POINTER_START;
        do {
            ScanResult<String> scanResult = node.scan(cursor, scanParams);
            keys.addAll(scanResult.getResult());
            cursor = scanResult.getCursor();
        } while (!ScanParams.SCAN_POINTER_START.equals(cursor));
        return keys;
    }
    // @AI-End F9vW2 20260921 Claude Code

    // @AI-Begin T6yU3 20260921 Claude Code
    /**
     * 单 key Redis 命令适配层：统一单机 Jedis 与集群 JedisCluster 的调用。
     * jedis 3.x 中 JedisCommands 与 JedisClusterCommands 为平行接口（无共同父接口），
     * 无法直接用接口统一分派，故定义本窄接口；所有方法均为单 key 命令，
     * 集群下由 JedisCluster 按 slot 自动路由，无 CROSSSLOT 风险。
     */
    private interface RedisSingleKeyCommands {
        Boolean exists(String key);
        String type(String key);
        Long ttl(String key);
        String get(String key);
        Long llen(String key);
        List<String> lrange(String key, long start, long stop);
        Set<String> smembers(String key);
        Long scard(String key);
        Map<String, String> hgetAll(String key);
        Long hlen(String key);
        Set<redis.clients.jedis.Tuple> zrangeWithScores(String key, long start, long stop);
        Long zcard(String key);
        String set(String key, String value);
        Long del(String key);
        Long rpush(String key, String... values);
        Long sadd(String key, String... members);
        Long hset(String key, Map<String, String> hash);
        Long hset(String key, String field, String value);
        Long hdel(String key, String... fields);
        Long zadd(String key, Map<String, Double> scoreMembers);
        Long expire(String key, long seconds);
        Long persist(String key);
        byte[] getBytes(byte[] key);
        Map<byte[], byte[]> hgetAllBytes(byte[] key);
        byte[] hgetBytes(byte[] key, byte[] field);
        String hget(String key, String field);
    }

    /**
     * 适配单机 Jedis
     */
    private RedisSingleKeyCommands adapt(Jedis jedis) {
        return new RedisSingleKeyCommands() {
            @Override public Boolean exists(String key) { return jedis.exists(key); }
            @Override public String type(String key) { return jedis.type(key); }
            @Override public Long ttl(String key) { return jedis.ttl(key); }
            @Override public String get(String key) { return jedis.get(key); }
            @Override public Long llen(String key) { return jedis.llen(key); }
            @Override public List<String> lrange(String key, long start, long stop) { return jedis.lrange(key, start, stop); }
            @Override public Set<String> smembers(String key) { return jedis.smembers(key); }
            @Override public Long scard(String key) { return jedis.scard(key); }
            @Override public Map<String, String> hgetAll(String key) { return jedis.hgetAll(key); }
            @Override public Long hlen(String key) { return jedis.hlen(key); }
            @Override public Set<redis.clients.jedis.Tuple> zrangeWithScores(String key, long start, long stop) { return jedis.zrangeWithScores(key, start, stop); }
            @Override public Long zcard(String key) { return jedis.zcard(key); }
            @Override public String set(String key, String value) { return jedis.set(key, value); }
            @Override public Long del(String key) { return jedis.del(key); }
            @Override public Long rpush(String key, String... values) { return jedis.rpush(key, values); }
            @Override public Long sadd(String key, String... members) { return jedis.sadd(key, members); }
            @Override public Long hset(String key, Map<String, String> hash) { return jedis.hset(key, hash); }
            @Override public Long hset(String key, String field, String value) { return jedis.hset(key, field, value); }
            @Override public Long hdel(String key, String... fields) { return jedis.hdel(key, fields); }
            @Override public Long zadd(String key, Map<String, Double> scoreMembers) { return jedis.zadd(key, scoreMembers); }
            @Override public Long expire(String key, long seconds) { return jedis.expire(key, seconds); }
            @Override public Long persist(String key) { return jedis.persist(key); }
            @Override public byte[] getBytes(byte[] key) { return jedis.get(key); }
            @Override public Map<byte[], byte[]> hgetAllBytes(byte[] key) { return jedis.hgetAll(key); }
            @Override public byte[] hgetBytes(byte[] key, byte[] field) { return jedis.hget(key, field); }
            @Override public String hget(String key, String field) { return jedis.hget(key, field); }
        };
    }

    /**
     * 适配集群 JedisCluster（单 key 命令按 slot 自动路由）
     */
    private RedisSingleKeyCommands adapt(JedisCluster cluster) {
        return new RedisSingleKeyCommands() {
            @Override public Boolean exists(String key) { return cluster.exists(key); }
            @Override public String type(String key) { return cluster.type(key); }
            @Override public Long ttl(String key) { return cluster.ttl(key); }
            @Override public String get(String key) { return cluster.get(key); }
            @Override public Long llen(String key) { return cluster.llen(key); }
            @Override public List<String> lrange(String key, long start, long stop) { return cluster.lrange(key, start, stop); }
            @Override public Set<String> smembers(String key) { return cluster.smembers(key); }
            @Override public Long scard(String key) { return cluster.scard(key); }
            @Override public Map<String, String> hgetAll(String key) { return cluster.hgetAll(key); }
            @Override public Long hlen(String key) { return cluster.hlen(key); }
            @Override public Set<redis.clients.jedis.Tuple> zrangeWithScores(String key, long start, long stop) { return cluster.zrangeWithScores(key, start, stop); }
            @Override public Long zcard(String key) { return cluster.zcard(key); }
            @Override public String set(String key, String value) { return cluster.set(key, value); }
            @Override public Long del(String key) { return cluster.del(key); }
            @Override public Long rpush(String key, String... values) { return cluster.rpush(key, values); }
            @Override public Long sadd(String key, String... members) { return cluster.sadd(key, members); }
            @Override public Long hset(String key, Map<String, String> hash) { return cluster.hset(key, hash); }
            @Override public Long hset(String key, String field, String value) { return cluster.hset(key, field, value); }
            @Override public Long hdel(String key, String... fields) { return cluster.hdel(key, fields); }
            @Override public Long zadd(String key, Map<String, Double> scoreMembers) { return cluster.zadd(key, scoreMembers); }
            @Override public Long expire(String key, long seconds) { return cluster.expire(key, seconds); }
            @Override public Long persist(String key) { return cluster.persist(key); }
            @Override public byte[] getBytes(byte[] key) { return cluster.get(key); }
            @Override public Map<byte[], byte[]> hgetAllBytes(byte[] key) { return cluster.hgetAll(key); }
            @Override public byte[] hgetBytes(byte[] key, byte[] field) { return cluster.hget(key, field); }
            @Override public String hget(String key, String field) { return cluster.hget(key, field); }
        };
    }
    // @AI-End T6yU3 20260921 Claude Code

    @Override
    public void updateHashField(RedisHashFieldUpdateRequest request) {
        ConnectionConfig config = repository.findById(Objects.requireNonNull(request.getConnectionId(), "connectionId"))
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        if (!DatabaseType.REDIS.getCode().equals(config.getDatabaseType())) {
            throw new RuntimeException("该连接不是Redis连接");
        }
        
        ConnectionDTO connectionDTO = convertToDTO(config);
        Jedis jedis = null;
        
        try {
            // @AI-Begin G4xY7 20260921 Claude Code
            // hset 为单 key 命令，集群经 JedisCluster 自动路由
            RedisSingleKeyCommands commands = isClusterMode(connectionDTO)
                    ? adapt(connectionManager.getJedisCluster(connectionDTO))
                    : adapt(jedis = connectionManager.getJedis(connectionDTO, request.getDatabase()));
            commands.hset(request.getKey(), request.getField(), request.getValue());
            // @AI-End G4xY7 20260921 Claude Code
        } catch (Exception e) {
            log.error("更新Hash字段失败", e);
            throw new RuntimeException("更新Hash字段失败: " + e.getMessage());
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
    public void deleteHashField(RedisHashFieldDeleteRequest request) {
        ConnectionConfig config = repository.findById(Objects.requireNonNull(request.getConnectionId(), "connectionId"))
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        if (!DatabaseType.REDIS.getCode().equals(config.getDatabaseType())) {
            throw new RuntimeException("该连接不是Redis连接");
        }
        
        ConnectionDTO connectionDTO = convertToDTO(config);
        Jedis jedis = null;
        
        try {
            // @AI-Begin H2zA5 20260921 Claude Code
            // hdel 为单 key 命令，集群经 JedisCluster 自动路由
            RedisSingleKeyCommands commands = isClusterMode(connectionDTO)
                    ? adapt(connectionManager.getJedisCluster(connectionDTO))
                    : adapt(jedis = connectionManager.getJedis(connectionDTO, request.getDatabase()));
            commands.hdel(request.getKey(), request.getField());
            // @AI-End H2zA5 20260921 Claude Code
        } catch (Exception e) {
            log.error("删除Hash字段失败", e);
            throw new RuntimeException("删除Hash字段失败: " + e.getMessage());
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
    public Object deserializeValue(RedisDeserializeRequest request) {
        ConnectionConfig config = repository.findById(Objects.requireNonNull(request.getConnectionId(), "connectionId"))
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        
        if (!DatabaseType.REDIS.getCode().equals(config.getDatabaseType())) {
            throw new RuntimeException("该连接不是Redis连接");
        }
        
        ConnectionDTO connectionDTO = convertToDTO(config);
        Jedis jedis = null;
        
        try {
            // @AI-Begin I6bC9 20260921 Claude Code
            // 字符串与二进制命令统一经适配层分发：单机/集群复用同一读取逻辑
            RedisSingleKeyCommands commands = isClusterMode(connectionDTO)
                    ? adapt(connectionManager.getJedisCluster(connectionDTO))
                    : adapt(jedis = connectionManager.getJedis(connectionDTO, request.getDatabase()));
            // @AI-End I6bC9 20260921 Claude Code

            if (!commands.exists(request.getKey())) {
                throw new RuntimeException("Key不存在: " + request.getKey());
            }

            String type = commands.type(request.getKey());
            byte[] rawBytes = null;

            // 获取原始字节数据
            if ("hash".equalsIgnoreCase(type) && request.getField() != null && !request.getField().isEmpty()) {
                // Hash类型的字段
                // 由于字段名可能是二进制数据，需要遍历所有字段来匹配
                // @AI-Begin K2fH6 20260921 Claude Code
                // key/field 的字节化必须显式 UTF-8，平台默认 charset（中文 Windows 为 GBK）会转坏非 ASCII 数据
                Map<byte[], byte[]> allFields = commands.hgetAllBytes(request.getKey().getBytes(StandardCharsets.UTF_8));
                String fieldStr = request.getField();
                boolean found = false;

                // 首先尝试字符串匹配
                for (Map.Entry<byte[], byte[]> entry : allFields.entrySet()) {
                    String keyStr = new String(entry.getKey(), StandardCharsets.UTF_8);
                    if (keyStr.equals(fieldStr)) {
                        rawBytes = entry.getValue();
                        found = true;
                        break;
                    }
                }
                // @AI-End K2fH6 20260921 Claude Code

                // 如果字符串匹配失败，尝试字节数组匹配
                if (!found) {
                    // @AI-Begin L8mP3 20260921 Claude Code
                    byte[] fieldBytes = request.getField().getBytes(StandardCharsets.UTF_8);
                    // @AI-End L8mP3 20260921 Claude Code
                    for (Map.Entry<byte[], byte[]> entry : allFields.entrySet()) {
                        if (java.util.Arrays.equals(entry.getKey(), fieldBytes)) {
                            rawBytes = entry.getValue();
                            found = true;
                            break;
                        }
                    }
                }

                // 如果还是没找到，尝试使用hget方法
                if (!found) {
                    // @AI-Begin M5nQ9 20260921 Claude Code
                    // 优先使用字节数组方式，避免二进制数据被字符串转换损坏
                    byte[] fieldBytes = request.getField().getBytes(StandardCharsets.UTF_8);
                    rawBytes = commands.hgetBytes(request.getKey().getBytes(StandardCharsets.UTF_8), fieldBytes);
                    if (rawBytes != null) {
                        found = true;
                    } else {
                        // 如果字节数组方式失败，再尝试字符串方式（仅用于文本字段）
                        String fieldValue = commands.hget(request.getKey(), request.getField());
                        if (fieldValue != null) {
                            rawBytes = fieldValue.getBytes(StandardCharsets.UTF_8);
                            found = true;
                        }
                    }
                    // @AI-End M5nQ9 20260921 Claude Code
                }

                if (!found || rawBytes == null) {
                    throw new RuntimeException("Hash字段不存在: " + request.getField());
                }
            } else if ("string".equalsIgnoreCase(type)) {
                // @AI-Begin N1rT4 20260921 Claude Code
                // String类型（key 显式按 UTF-8 字节化）
                rawBytes = commands.getBytes(request.getKey().getBytes(StandardCharsets.UTF_8));
                // @AI-End N1rT4 20260921 Claude Code
                if (rawBytes == null) {
                    throw new RuntimeException("值为空");
                }
            } else {
                throw new RuntimeException("不支持的类型: " + type);
            }
            
            // 根据格式反序列化
            String format = request.getFormat().toLowerCase();
            switch (format) {
                case "javaserialize":
                    return deserializeJava(rawBytes);
                case "phpserialize":
                    // PHP序列化需要特殊处理，暂时返回原始数据
                    throw new RuntimeException("PHP序列化暂不支持");
                case "msgpack":
                    // MessagePack需要特殊库，暂时返回原始数据
                    throw new RuntimeException("MessagePack序列化暂不支持");
                case "pickle":
                    // Python Pickle需要特殊处理，暂时返回原始数据
                    throw new RuntimeException("Pickle序列化暂不支持");
                default:
                    throw new RuntimeException("不支持的序列化格式: " + format);
            }
        } catch (Exception e) {
            log.error("反序列化失败", e);
            throw new RuntimeException("反序列化失败: " + e.getMessage());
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
     * Java反序列化 - 统一转换为Map结构
     * 流程：读取Java序列化字节流 → 解析为Map → Jackson自动转为JSON
     */
    private Object deserializeJava(byte[] bytes) {
        try {
            // 检查数据长度
            if (bytes == null || bytes.length < 2) {
                Map<String, Object> error = new LinkedHashMap<>();
                error.put("_error", "数据为空或太短");
                error.put("_length", bytes != null ? bytes.length : 0);
                return error;
            }
            
            // 检查是否是Java序列化格式（魔数：0xAC 0xED）
            if (bytes[0] != (byte)0xAC || bytes[1] != (byte)0xED) {
                // 检查是否包含UTF-8替换字符（0xEF 0xBF 0xBD），这通常表示数据被错误地转换为字符串
                if (bytes.length >= 3 && bytes[0] == (byte)0xEF && bytes[1] == (byte)0xBF && bytes[2] == (byte)0xBD) {
                    Map<String, Object> error = new LinkedHashMap<>();
                    error.put("_error", "数据可能被错误地转换为字符串，导致二进制数据损坏");
                    error.put("_note", "检测到UTF-8替换字符，建议使用字节数组方式获取数据");
                    error.put("_expected", "0xAC 0xED (Java序列化魔数)");
                    StringBuilder hex = new StringBuilder();
                    int len = Math.min(bytes.length, 10);
                    for (int i = 0; i < len; i++) {
                        if (i > 0) hex.append(" ");
                        hex.append(String.format("0x%02X", bytes[i] & 0xFF));
                    }
                    error.put("_actual", hex.toString());
                    error.put("_dataLength", bytes.length);
                    log.warn("数据可能被错误转换，前{}字节: {} (包含UTF-8替换字符)", len, hex.toString());
                    return error;
                }
                
                // 如果不是Java序列化格式，返回错误信息，包含前几个字节的十六进制表示
                Map<String, Object> error = new LinkedHashMap<>();
                error.put("_error", "不是有效的Java序列化数据");
                error.put("_expected", "0xAC 0xED");
                StringBuilder hex = new StringBuilder();
                int len = Math.min(bytes.length, 10);
                for (int i = 0; i < len; i++) {
                    if (i > 0) hex.append(" ");
                    hex.append(String.format("0x%02X", bytes[i] & 0xFF));
                }
                error.put("_actual", hex.toString());
                error.put("_dataLength", bytes.length);
                log.warn("不是有效的Java序列化数据，前{}字节: {}", len, hex.toString());
                return error;
            }
            
            // 解析序列化流，转换为Map结构
            Map<String, Object> result = parseSerializedDataToMap(bytes);
            
            // Jackson会自动将Map序列化为JSON（Spring会处理）
            return result;
        } catch (Exception e) {
            log.error("Java反序列化失败", e);
            Map<String, Object> error = new LinkedHashMap<>();
            error.put("_error", "Java反序列化失败");
            error.put("_message", e.getMessage());
            error.put("_exception", e.getClass().getName());
            return error;
        }
    }
    
    /**
     * 解析Java序列化数据并转换为Map结构
     * 使用手动解析方式（类似jdeserialize的功能）
     * 如果将来需要，可以替换为jdeserialize库
     */
    private Map<String, Object> parseSerializedDataToMap(byte[] bytes) {
        Map<String, Object> result = new LinkedHashMap<>();
        try {
            java.io.ByteArrayInputStream bais = new java.io.ByteArrayInputStream(bytes);
            java.io.DataInputStream dis = new java.io.DataInputStream(bais);
            
            // 检查魔数 (0xAC 0xED)
            short magic = dis.readShort();
            if (magic != (short)0xACED) {
                result.put("_error", "不是有效的Java序列化数据，魔数不匹配");
                result.put("_expected", "0xACED");
                result.put("_actual", String.format("0x%04X", magic & 0xFFFF));
                return result;
            }
            
            // 读取版本号
            short version = dis.readShort();
            result.put("_version", version);
            
            // 读取TC标记
            byte tc = dis.readByte();
            result.put("_tc", String.format("0x%02X", tc & 0xFF));
            
            if (tc == 0x73) { // TC_OBJECT
                try {
                    Map<String, Object> objMap = parseObjectToMap(dis);
                    result.putAll(objMap);
                } catch (java.io.EOFException e) {
                    result.put("_error", "数据不完整，已解析部分信息");
                    result.put("_errorType", "EOFException");
                    log.warn("解析对象时数据不完整", e);
                }
            } else if (tc == 0x74) { // TC_STRING
                try {
                    // 字符串包装成Map，保持统一格式
                    result.put("_type", "string");
                    result.put("_value", readUTF(dis));
                } catch (java.io.EOFException e) {
                    result.put("_error", "数据不完整，无法读取完整字符串");
                    result.put("_errorType", "EOFException");
                    log.warn("读取字符串时数据不完整", e);
                }
            } else if (tc == 0x70) { // TC_NULL
                // null也包装成Map
                result.put("_type", "null");
                result.put("_value", null);
            } else if (tc == 0x75) { // TC_ARRAY
                try {
                    Map<String, Object> arrayMap = parseArrayToMap(dis);
                    result.putAll(arrayMap);
                } catch (java.io.EOFException e) {
                    result.put("_error", "数据不完整，已解析部分数组信息");
                    result.put("_errorType", "EOFException");
                    log.warn("解析数组时数据不完整", e);
                }
            } else {
                result.put("_error", "不支持的序列化类型");
                result.put("_tc", String.format("0x%02X", tc & 0xFF));
            }
        } catch (java.io.EOFException e) {
            log.warn("解析序列化数据时到达文件末尾", e);
            result.put("_error", "数据不完整");
            result.put("_errorType", "EOFException");
        } catch (Exception e) {
            log.error("解析序列化数据失败", e);
            result.put("_error", "解析失败");
            result.put("_errorMessage", e.getMessage());
            result.put("_errorType", e.getClass().getName());
        }
        return result;
    }
    
    /**
     * 解析对象为Map
     * 类似jdeserialize的功能：解析序列化流并构建Map结构
     */
    private Map<String, Object> parseObjectToMap(java.io.DataInputStream dis) throws java.io.IOException {
        Map<String, Object> result = new LinkedHashMap<>();
        
        // 读取类描述符
        byte classDesc = dis.readByte();
        result.put("_classDesc", String.format("0x%02X", classDesc & 0xFF));
        
        if (classDesc == 0x72) { // TC_CLASSDESC
            try {
                // 读取类名
                String className = readUTF(dis);
                result.put("_class", className);
                
                // 读取序列化版本ID
                long serialVersionUID = dis.readLong();
                result.put("_serialVersionUID", serialVersionUID);
                
                // 读取标志位（Java 序列化格式，用于调试可放入 result）
                byte classDescFlags = dis.readByte();
                result.put("_classDescFlags", classDescFlags);
                
                // 读取字段数量
                short fieldCount = dis.readShort();
                result.put("_fieldCount", fieldCount);
                
                // 读取字段信息
                List<FieldInfo> fields = new ArrayList<>();
                for (int i = 0; i < fieldCount; i++) {
                    try {
                        byte typeCode = dis.readByte();
                        String fieldName = readUTF(dis);
                        fields.add(new FieldInfo(fieldName, typeCode));
                    } catch (java.io.EOFException e) {
                        log.warn("读取字段信息时数据不完整，已读取{}个字段", i);
                        result.put("_partialFields", true);
                        break;
                    }
                }
                result.put("_fieldsRead", fields.size());
                
                // 读取类描述符结束标记
                try {
                    dis.readByte(); // TC_ENDBLOCKDATA
                } catch (java.io.EOFException e) {
                    log.warn("读取结束标记时数据不完整");
                }
                
                // 读取字段值并直接放入result（字段名作为key）
                // 这样Jackson可以直接将Map转为JSON
                for (FieldInfo field : fields) {
                    try {
                        Object value = readFieldValueByType(dis, field.typeCode);
                        result.put(field.name, value);
                    } catch (java.io.EOFException e) {
                        log.warn("读取字段{}的值时数据不完整", field.name);
                        result.put(field.name, "[数据不完整]");
                        break;
                    } catch (Exception e) {
                        log.warn("读取字段{}的值失败: {}", field.name, e.getMessage());
                        result.put(field.name, "[读取失败: " + e.getMessage() + "]");
                    }
                }
            } catch (java.io.EOFException e) {
                log.warn("解析对象时数据不完整", e);
                result.put("_error", "数据不完整");
                result.put("_errorType", "EOFException");
            }
        } else if (classDesc == 0x71) { // TC_REFERENCE
            try {
                int handle = dis.readInt();
                result.put("_reference", handle);
                result.put("_note", "对象引用");
            } catch (java.io.EOFException e) {
                result.put("_error", "读取引用时数据不完整");
                result.put("_errorType", "EOFException");
            }
        } else {
            result.put("_error", "不支持的类描述符类型");
            result.put("_classDesc", String.format("0x%02X", classDesc & 0xFF));
        }
        
        return result;
    }
    
    /**
     * 解析数组为Map
     */
    private Map<String, Object> parseArrayToMap(java.io.DataInputStream dis) throws java.io.IOException {
        Map<String, Object> result = new LinkedHashMap<>();
        
        // 读取类描述符
        byte classDesc = dis.readByte();
        if (classDesc == 0x72) { // TC_CLASSDESC
            // 读取数组类名
            String arrayClassName = readUTF(dis);
            result.put("_class", arrayClassName);
            result.put("_type", "array");
            
            // 读取序列化版本ID
            dis.readLong();
            
            // 读取标志位
            dis.readByte();
            
            // 数组没有字段，直接读取结束标记
            dis.readByte(); // TC_ENDBLOCKDATA
            
            // 读取数组长度
            int length = dis.readInt();
            result.put("_length", length);
            
            // 读取数组元素
            List<Object> elements = new ArrayList<>();
            char elementType = arrayClassName.charAt(arrayClassName.length() - 2); // 获取元素类型
            for (int i = 0; i < length; i++) {
                Object element = readArrayElement(dis, elementType);
                elements.add(element);
            }
            result.put("_elements", elements);
        } else {
            throw new RuntimeException("不支持的数组类描述符类型");
        }
        
        return result;
    }
    
    /**
     * 根据类型代码读取字段值
     */
    private Object readFieldValueByType(java.io.DataInputStream dis, byte typeCode) throws java.io.IOException {
        switch (typeCode) {
            case 'B': // byte
                return dis.readByte();
            case 'C': // char
                return dis.readChar();
            case 'D': // double
                return dis.readDouble();
            case 'F': // float
                return dis.readFloat();
            case 'I': // int
                return dis.readInt();
            case 'J': // long
                return dis.readLong();
            case 'S': // short
                return dis.readShort();
            case 'Z': // boolean
                return dis.readBoolean();
            case '[': // array
                return parseArrayToMap(dis);
            case 'L': // object
                return readObjectValue(dis);
            default:
                throw new RuntimeException("不支持的字段类型: " + (char)typeCode);
        }
    }
    
    /**
     * 读取对象值（可能是字符串、null、引用或嵌套对象）
     * 返回Object类型，可以是String、Map或其他类型
     */
    private Object readObjectValue(java.io.DataInputStream dis) throws java.io.IOException {
        byte tc = dis.readByte();
        switch (tc) {
            case 0x74: // TC_STRING
                // 字符串直接返回，不需要包装
                return readUTF(dis);
            case 0x70: // TC_NULL
                return null;
            case 0x71: // TC_REFERENCE
                int handle = dis.readInt();
                Map<String, Object> ref = new LinkedHashMap<>();
                ref.put("_reference", handle);
                ref.put("_note", "对象引用");
                return ref;
            case 0x73: // TC_OBJECT
                return parseObjectToMap(dis);
            case 0x75: // TC_ARRAY
                return parseArrayToMap(dis);
            default:
                Map<String, Object> unknown = new LinkedHashMap<>();
                unknown.put("_type", "unknown");
                unknown.put("_tc", String.format("0x%02X", tc & 0xFF));
                return unknown;
        }
    }
    
    /**
     * 读取数组元素
     */
    private Object readArrayElement(java.io.DataInputStream dis, char elementType) throws java.io.IOException {
        switch (elementType) {
            case 'B': return dis.readByte();
            case 'C': return dis.readChar();
            case 'D': return dis.readDouble();
            case 'F': return dis.readFloat();
            case 'I': return dis.readInt();
            case 'J': return dis.readLong();
            case 'S': return dis.readShort();
            case 'Z': return dis.readBoolean();
            case 'L': // 对象数组
                return readObjectValue(dis);
            default:
                throw new RuntimeException("不支持的数组元素类型: " + elementType);
        }
    }
    
    /**
     * 字段信息
     */
    private static class FieldInfo {
        String name;
        byte typeCode;
        
        FieldInfo(String name, byte typeCode) {
            this.name = name;
            this.typeCode = typeCode;
        }
    }
    
    /**
     * 手动解析Java序列化数据（当类不存在时）- 已废弃，使用parseSerializedDataToMap代替
     * @deprecated 使用 parseSerializedDataToMap 代替
     */
    @Deprecated
    @SuppressWarnings("unused")
    private Object parseSerializedDataWithoutClass(byte[] bytes, String className) {
        try {
            java.io.ByteArrayInputStream bais = new java.io.ByteArrayInputStream(bytes);
            java.io.DataInputStream dis = new java.io.DataInputStream(bais);
            
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("_className", className);
            result.put("_note", "类不在classpath中，以下为解析的原始数据");
            result.put("_dataLength", bytes.length);
            
            try {
                // 检查魔数 (0xAC 0xED)
                short magic = dis.readShort();
                if (magic != (short)0xACED) {
                    result.put("_error", "不是有效的Java序列化数据，魔数不匹配: 0x" + Integer.toHexString(magic & 0xFFFF));
                    return result;
                }
                
                // 读取版本号 (通常是0x0005)
                short version = dis.readShort();
                result.put("_version", version);
                
                // 读取TC_OBJECT (0x73) 或其他标记
                byte tc = dis.readByte();
                result.put("_tc", String.format("0x%02X", tc & 0xFF));
                
                if (tc == 0x73) { // TC_OBJECT
                    // 读取类描述符
                    byte classDesc = dis.readByte();
                    result.put("_classDesc", String.format("0x%02X", classDesc & 0xFF));
                    
                    if (classDesc == 0x72) { // TC_CLASSDESC
                        // 读取类名长度和类名
                        String actualClassName = readUTF(dis);
                        result.put("_actualClassName", actualClassName);
                        
                        // 读取序列化版本ID (8字节)
                        long serialVersionUID = dis.readLong();
                        result.put("_serialVersionUID", serialVersionUID);
                        
                        // 读取标志位
                        byte flags = dis.readByte();
                        result.put("_flags", String.format("0x%02X", flags & 0xFF));
                        
                        // 读取字段数量
                        short fieldCount = dis.readShort();
                        result.put("_fieldCount", fieldCount);
                        
                        // 读取字段信息
                        List<Map<String, Object>> fieldInfo = new ArrayList<>();
                        for (int i = 0; i < fieldCount; i++) {
                            try {
                                Map<String, Object> field = new LinkedHashMap<>();
                                byte typeCode = dis.readByte();
                                String typeName = getTypeName(typeCode);
                                field.put("type", typeName);
                                field.put("typeCode", String.format("0x%02X", typeCode & 0xFF));
                                String fieldName = readUTF(dis);
                                field.put("name", fieldName);
                                fieldInfo.add(field);
                            } catch (Exception ex) {
                                log.warn("读取字段信息失败: {}", ex.getMessage());
                                fieldInfo.add(Collections.singletonMap("error", "读取失败: " + ex.getMessage()));
                                break;
                            }
                        }
                        result.put("_fields", fieldInfo);
                        
                        // 读取类描述符结束标记
                        try {
                            byte endBlock = dis.readByte();
                            result.put("_endBlock", String.format("0x%02X", endBlock & 0xFF));
                        } catch (Exception ex) {
                            log.warn("读取结束标记失败: {}", ex.getMessage());
                        }
                        
                        // 尝试读取字段值
                        Map<String, Object> fieldValues = new LinkedHashMap<>();
                        for (Map<String, Object> field : fieldInfo) {
                            String fieldName = (String) field.get("name");
                            if (fieldName == null) {
                                continue;
                            }
                            String typeName = (String) field.get("type");
                            try {
                                Object value = readFieldValue(dis, typeName);
                                fieldValues.put(fieldName, value);
                            } catch (Exception ex) {
                                String errorMsg = ex.getMessage();
                                if (errorMsg == null) {
                                    errorMsg = ex.getClass().getSimpleName();
                                }
                                fieldValues.put(fieldName, "[无法解析: " + errorMsg + "]");
                            }
                        }
                        result.put("_fieldValues", fieldValues);
                    } else {
                        result.put("_error", "不支持的类描述符类型: 0x" + String.format("%02X", classDesc & 0xFF));
                    }
                } else {
                    result.put("_error", "不是对象类型，TC标记: 0x" + String.format("%02X", tc & 0xFF));
                }
            } catch (java.io.EOFException e) {
                log.warn("解析序列化数据时到达文件末尾: {}", e.getMessage());
                result.put("_parseError", "数据不完整，可能已读取部分信息");
                result.put("_parseErrorType", "EOFException");
            } catch (Exception e) {
                String errorMsg = e.getMessage();
                if (errorMsg == null) {
                    errorMsg = e.getClass().getName() + ": " + (e.getCause() != null ? e.getCause().getMessage() : "未知错误");
                }
                log.warn("解析序列化数据时出错: {} - {}", errorMsg, e.getClass().getName(), e);
                result.put("_parseError", errorMsg);
                result.put("_parseErrorType", e.getClass().getName());
                if (e.getCause() != null) {
                    result.put("_parseErrorCause", e.getCause().getMessage());
                }
            }
            
            return result;
        } catch (Exception e) {
            log.error("手动解析序列化数据失败", e);
            Map<String, Object> error = new LinkedHashMap<>();
            error.put("_error", "类未找到且无法解析");
            error.put("_className", className);
            error.put("_message", "无法反序列化，因为类不在classpath中: " + className);
            String errorMsg = e.getMessage();
            if (errorMsg == null) {
                errorMsg = e.getClass().getName();
            }
            error.put("_exception", errorMsg);
            return error;
        }
    }
    
    /**
     * 读取UTF字符串
     */
    private String readUTF(java.io.DataInput in) throws java.io.IOException {
        short len = in.readShort();
        if (len < 0) {
            throw new java.io.IOException("无效的字符串长度: " + len);
        }
        byte[] bytes = new byte[len];
        in.readFully(bytes);
        return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
    }
    
    /**
     * 根据类型名称从流中读取一个字段值（用于解析类描述后的字段值块）
     */
    private Object readFieldValue(java.io.DataInputStream dis, String typeName) throws java.io.IOException {
        if (typeName == null) {
            throw new java.io.IOException("typeName is null");
        }
        switch (typeName) {
            case "byte": return dis.readByte();
            case "char": return dis.readChar();
            case "double": return dis.readDouble();
            case "float": return dis.readFloat();
            case "int": return dis.readInt();
            case "long": return dis.readLong();
            case "short": return dis.readShort();
            case "boolean": return dis.readBoolean();
            case "array": return parseArrayToMap(dis);
            case "object": return readObjectValue(dis);
            default:
                if (typeName.startsWith("unknown(")) {
                    throw new java.io.IOException("无法读取未知类型: " + typeName);
                }
                return readObjectValue(dis);
        }
    }

    /**
     * 获取类型名称
     */
    private String getTypeName(byte typeCode) {
        switch (typeCode) {
            case 'B': return "byte";
            case 'C': return "char";
            case 'D': return "double";
            case 'F': return "float";
            case 'I': return "int";
            case 'J': return "long";
            case 'S': return "short";
            case 'Z': return "boolean";
            case '[': return "array";
            case 'L': return "object";
            default: return "unknown(" + typeCode + ")";
        }
    }
    
    
    
    /**
     * 将Java对象转换为JSON兼容的对象（供反射/导出等场景使用）
     */
    @SuppressWarnings("unused")
    private Object convertToJsonCompatible(Object obj) {
        if (obj == null) {
            return null;
        }
        
        // 如果是基本类型或字符串，直接返回
        if (obj instanceof String || obj instanceof Number || obj instanceof Boolean) {
            return obj;
        }
        
        // 如果是数组
        if (obj.getClass().isArray()) {
            int length = java.lang.reflect.Array.getLength(obj);
            List<Object> list = new ArrayList<>();
            for (int i = 0; i < length; i++) {
                Object element = java.lang.reflect.Array.get(obj, i);
                list.add(convertToJsonCompatible(element));
            }
            return list;
        }
        
        // 如果是集合
        if (obj instanceof java.util.Collection) {
            List<Object> list = new ArrayList<>();
            for (Object item : (java.util.Collection<?>) obj) {
                list.add(convertToJsonCompatible(item));
            }
            return list;
        }
        
        // 如果是Map
        if (obj instanceof java.util.Map) {
            Map<String, Object> map = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : ((java.util.Map<?, ?>) obj).entrySet()) {
                String key = entry.getKey() != null ? entry.getKey().toString() : "null";
                map.put(key, convertToJsonCompatible(entry.getValue()));
            }
            return map;
        }
        
        // 其他对象，使用反射转换为Map
        try {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("_class", obj.getClass().getName());
            
            java.lang.reflect.Field[] fields = obj.getClass().getDeclaredFields();
            for (java.lang.reflect.Field field : fields) {
                field.setAccessible(true);
                try {
                    Object value = field.get(obj);
                    map.put(field.getName(), convertToJsonCompatible(value));
                } catch (IllegalAccessException e) {
                    // 忽略无法访问的字段
                }
            }
            
            // 如果有getter方法，也尝试调用
            java.lang.reflect.Method[] methods = obj.getClass().getMethods();
            for (java.lang.reflect.Method method : methods) {
                String methodName = method.getName();
                if (methodName.startsWith("get") && methodName.length() > 3 
                    && method.getParameterCount() == 0
                    && !methodName.equals("getClass")) {
                    try {
                        String fieldName = methodName.substring(3, 4).toLowerCase() + methodName.substring(4);
                        if (!map.containsKey(fieldName)) {
                            Object value = method.invoke(obj);
                            map.put(fieldName, convertToJsonCompatible(value));
                        }
                    } catch (Exception e) {
                        // 忽略调用失败的getter
                    }
                }
            }
            
            return map;
        } catch (Exception e) {
            log.warn("转换对象失败: {}", e.getMessage());
            // 如果转换失败，返回字符串表示
            return obj.toString();
        }
    }
    
    /**
     * 字节数组转十六进制字符串（供调试/展示使用）
     */
    @SuppressWarnings("unused")
    private String bytesToHex(byte[] bytes) {
        StringBuilder hex = new StringBuilder();
        for (byte b : bytes) {
            hex.append(String.format("%02X", b));
        }
        return hex.toString();
    }
}

