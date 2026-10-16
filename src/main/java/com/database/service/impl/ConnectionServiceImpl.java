package com.database.service.impl;

import com.database.dto.ConnectionDTO;
import com.database.dto.ConnectionTestResult;
import com.database.enums.DatabaseType;
import com.database.model.ConnectionConfig;
import com.database.kafka.KafkaClientPropertiesFactory;
import com.database.kafka.KafkaConnectionManager;
import com.database.model.SystemUser;
import com.database.model.UserConnectionGrant;
import com.database.repository.ConnectionConfigRepository;
import com.database.repository.SystemUserRepository;
import com.database.repository.UserConnectionGrantRepository;
import com.database.service.AuthorizationService;
import com.database.service.ConnectionService;
import com.database.util.ConnectionManager;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
// @AI-Begin r5Kq8 20260929 Claude Code
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
// @AI-End r5Kq8 20260929 Claude Code

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ConnectionServiceImpl implements ConnectionService {
    
    private final ConnectionConfigRepository repository;
    private final ConnectionManager connectionManager;
    private final KafkaConnectionManager kafkaConnectionManager;
    private final ObjectMapper objectMapper = new ObjectMapper();
    // @AI-Begin Ba7Sv 20260625 Claude
    private final AuthorizationService authorizationService;
    private final SystemUserRepository userRepository;
    private final UserConnectionGrantRepository grantRepository;
    // @AI-End Ba7Sv 20260625 Claude
    
    @Override
    @Transactional
    public ConnectionConfig save(ConnectionDTO dto) {
        validateConnectionDTO(dto);
        ConnectionConfig config = new ConnectionConfig();
        convertDtoToEntity(dto, config);
        ConnectionConfig saved = repository.save(config);
        // @AI-Begin p8Wk4 20260929 Claude Code
        // 同一行被重新保存时清除 JDBC 删除墓碑，否则该 id 永远无法再借出连接
        connectionManager.clearConnectionTombstone(saved.getId());
        // @AI-End p8Wk4 20260929 Claude Code
        // @AI-Begin Ba8Sv 20260625 Claude
        // 创建者自动获得该连接的 WRITE 资源授权，避免新建后无法访问
        grantCreatorAccess(saved.getId());
        // @AI-End Ba8Sv 20260625 Claude
        return saved;
    }
    
    @Override
    @Transactional
    public ConnectionConfig update(Long id, ConnectionDTO dto) {
        validateConnectionDTO(dto);
        ConnectionConfig config = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        // @AI-Begin n3Xp8 20260929 Claude Code
        // 覆盖写前先留存旧配置：旧端点的 Redis 池/集群需要据此驱逐
        ConnectionDTO oldDto = convertEntityToDto(config);
        boolean oldWasRedis = DatabaseType.REDIS.getCode().equals(config.getDatabaseType());
        // @AI-End n3Xp8 20260929 Claude Code
        convertDtoToEntity(dto, config);
        // @AI-Begin k9Wm4 20260929 Claude Code
        // 仅当端点真正变化（改主机/端口/密码，或由 Redis 改为其他类型）才驱逐旧资源；
        // 改名等非端点编辑不再关闭共享池，避免无谓中断在途请求
        if (oldWasRedis) {
            boolean stillRedis = DatabaseType.REDIS.getCode().equals(dto.getDatabaseType());
            boolean endpointChanged = !stillRedis
                    || !connectionManager.redisEndpointKey(oldDto)
                            .equals(connectionManager.redisEndpointKey(dto));
            if (endpointChanged) {
                connectionManager.evictRedis(oldDto);
            }
        }
        // @AI-End k9Wm4 20260929 Claude Code
        kafkaConnectionManager.evict(id);
        return repository.save(config);
    }

    @Override
    @Transactional
    public void delete(Long id) {
        // @AI-Begin f2Qr7 20260929 Claude Code
        // 删除前读取配置，若是 Redis 先驱逐其连接池/集群连接
        ConnectionConfig config = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        if (DatabaseType.REDIS.getCode().equals(config.getDatabaseType())) {
            connectionManager.evictRedis(convertEntityToDto(config));
        }
        // @AI-End f2Qr7 20260929 Claude Code
        repository.deleteById(id);
        connectionManager.closeConnection(id);
        kafkaConnectionManager.evict(id);
        // @AI-Begin w7Kx3 20260929 Claude Code
        // closeConnection 在事务提交前已登记删除墓碑；若事务最终回滚，配置行恢复，
        // 必须撤销墓碑，否则存活配置会被永久封死（物理连接已关，下次取连接惰性重建）
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == TransactionSynchronization.STATUS_ROLLED_BACK) {
                        connectionManager.clearConnectionTombstone(id);
                    }
                }
            });
        }
        // @AI-End w7Kx3 20260929 Claude Code
    }
    
    @Override
    public ConnectionConfig findById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
    }
    
    @Override
    public List<ConnectionConfig> findAll() {
        // @AI-Begin Ba9Sv 20260625 Claude
        List<ConnectionConfig> all = repository.findAll();
        List<Long> visible = authorizationService.visibleConnectionIds(currentUsername());
        if (visible == null) {
            return all; // ADMIN 可见全部
        }
        Set<Long> visibleSet = new HashSet<>(visible);
        return all.stream()
                .filter(c -> visibleSet.contains(c.getId()))
                .collect(Collectors.toList());
        // @AI-End Ba9Sv 20260625 Claude
    }

    // @AI-Begin Bb1Sv 20260625 Claude
    /**
     * 为当前用户对指定连接授予 WRITE 资源权限（幂等）。
     */
    private void grantCreatorAccess(Long connectionId) {
        String username = currentUsername();
        if (username == null) {
            return;
        }
        SystemUser user = userRepository.findByUsername(username).orElse(null);
        if (user == null) {
            return;
        }
        if (grantRepository.existsByUserIdAndTargetTypeAndTargetId(
                user.getId(), "CONNECTION", connectionId)) {
            return;
        }
        UserConnectionGrant grant = new UserConnectionGrant();
        grant.setUserId(user.getId());
        grant.setTargetType("CONNECTION");
        grant.setTargetId(connectionId);
        grant.setPermission("WRITE");
        grantRepository.save(grant);
    }

    private String currentUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : null;
    }
    // @AI-End Bb1Sv 20260625 Claude
    
    @Override
    public ConnectionTestResult testConnection(ConnectionDTO dto) {
        try {
            DatabaseType dbType = DatabaseType.fromCode(dto.getDatabaseType());
            if (dbType == DatabaseType.REDIS) {
                return connectionManager.testRedisConnection(dto);
            } else if (dbType == DatabaseType.KAFKA) {
                return connectionManager.testKafkaConnection(dto);
            } else {
                return connectionManager.testJdbcConnection(dto, dbType);
            }
        } catch (Exception e) {
            log.error("测试连接失败", e);
            String errorMessage = e.getMessage();
            if (errorMessage == null || errorMessage.trim().isEmpty()) {
                errorMessage = "连接测试失败: " + e.getClass().getSimpleName();
            }
            return ConnectionTestResult.error(errorMessage);
        }
    }

    // @AI-Begin k3Xp8 20260929 Claude Code
    /** 从动态参数判断是否为集群模式；参数缺失按单机处理。 */
    private static boolean isClusterModeParam(ConnectionDTO dto) {
        Map<String, String> params = dto.getDynamicParams();
        return params != null && "true".equalsIgnoreCase(params.get("redisClusterMode"));
    }
    // @AI-End k3Xp8 20260929 Claude Code

    private void validateConnectionDTO(ConnectionDTO dto) {
        // @AI-Begin Cv2Ev 20260625 Claude
        // 校验环境与写保护取值合法（非法值会抛出 IllegalArgumentException）
        com.database.enums.ConnectionEnv.fromName(dto.getEnv());
        com.database.enums.WriteProtection.fromName(dto.getWriteProtection());
        // @AI-End Cv2Ev 20260625 Claude
        DatabaseType dbType = DatabaseType.fromCode(dto.getDatabaseType());
        if (dbType == DatabaseType.REDIS || dbType == DatabaseType.KAFKA) {
            if (dto.getHost() == null || dto.getHost().trim().isEmpty()) {
                throw new RuntimeException("主机地址不能为空");
            }
            // @AI-Begin n2Kw6 20260929 Claude Code
            // 集群模式在保存入口严格校验节点串，避免畸形节点配置落库后无法删除、无法编辑
            if (dbType == DatabaseType.REDIS && isClusterModeParam(dto)) {
                ConnectionManager.validateClusterNodesText(
                        dto.getDynamicParams().get("redisClusterNodes"));
            }
            // @AI-End n2Kw6 20260929 Claude Code
            // @AI-Begin w3N9k 20260512 @@Qoder
            if (dbType == DatabaseType.KAFKA) {
                KafkaClientPropertiesFactory.validateKafkaDynamicParams(dto.getDynamicParams());
            }
            // @AI-End w3N9k 20260512 @@Qoder
            return;
        }
        if (dto.getDatabase() == null || dto.getDatabase().trim().isEmpty()) {
            throw new RuntimeException("数据库名不能为空");
        }
        if (dto.getUsername() == null || dto.getUsername().trim().isEmpty()) {
            throw new RuntimeException("用户名不能为空");
        }
        if (dto.getPassword() == null || dto.getPassword().trim().isEmpty()) {
            throw new RuntimeException("密码不能为空");
        }
    }
    
    private void convertDtoToEntity(ConnectionDTO dto, ConnectionConfig config) {
        config.setName(dto.getName());
        config.setDatabaseType(dto.getDatabaseType());
        config.setHost(dto.getHost());
        DatabaseType dbType = DatabaseType.fromCode(dto.getDatabaseType());
        if (dbType == DatabaseType.KAFKA) {
            int port = dto.getPort() != null ? dto.getPort() : 9092;
            config.setPort(port);
        } else {
            config.setPort(dto.getPort());
        }
        // @AI-Begin Cn9Wq 20260918 Claude
        // 空串统一归一为 null，不再兜底成空串：这三列已改为可空，Kafka/Redis 连接本就不使用它们。
        // 归一之后两种内部库存的是同一个值——达梦会把 '' 当作 NULL，不归一就会出现 H2 存 ''、
        // 达梦存 NULL 的分歧。这里不做 trim，避免破坏首尾含空格的密码。
        config.setDatabase(emptyToNull(dto.getDatabase()));
        config.setUsername(emptyToNull(dto.getUsername()));
        config.setPassword(emptyToNull(dto.getPassword()));
        // @AI-End Cn9Wq 20260918 Claude
        config.setSchema(dto.getSchema());
        config.setAutoCommit(dto.getAutoCommit() != null ? dto.getAutoCommit() : true);

        // @AI-Begin Ce4Ev 20260625 Claude
        // 归一化后写入，保证存储为枚举的标准大写名称
        config.setEnv(com.database.enums.ConnectionEnv.fromName(dto.getEnv()).name());
        config.setWriteProtection(com.database.enums.WriteProtection.fromName(dto.getWriteProtection()).name());
        // @AI-End Ce4Ev 20260625 Claude

        // @AI-Begin H2jLk 20260708 Claude
        // 连接方式：仅 Oracle 生效，默认 SID（向后兼容）
        config.setConnectType(dto.getConnectType() != null ? dto.getConnectType() : "SID");
        // @AI-End H2jLk 20260708 Claude

        // @AI-Begin Tp5Mw 20261009 Claude Code
        // 登录身份：仅 Oracle 生效，默认 DEFAULT（普通登录）
        config.setOracleLoginRole(dto.getOracleLoginRole() != null ? dto.getOracleLoginRole() : "DEFAULT");
        // @AI-End Tp5Mw 20261009 Claude Code

        // 转换动态参数：Map -> JSON字符串
        if (dto.getDynamicParams() != null && !dto.getDynamicParams().isEmpty()) {
            try {
                config.setDynamicParams(objectMapper.writeValueAsString(dto.getDynamicParams()));
            } catch (Exception e) {
                log.warn("序列化动态参数失败", e);
                config.setDynamicParams(null);
            }
        } else {
            config.setDynamicParams(null);
        }
    }
    
    // @AI-Begin Cn5Zr 20260918 Claude
    /** 空串归一为 null；不做 trim，密码首尾的空格可能是有效字符。包内可见以便单测。 */
    static String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
    // @AI-End Cn5Zr 20260918 Claude

    /**
     * 将实体转换为DTO（用于查询时）
     */
    @Override
    public ConnectionDTO convertEntityToDto(ConnectionConfig config) {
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

        // @AI-Begin Cd8Ev 20260625 Claude
        dto.setEnv(config.getEnv() != null ? config.getEnv() : "DEV");
        dto.setWriteProtection(config.getWriteProtection() != null ? config.getWriteProtection() : "NONE");
        // @AI-End Cd8Ev 20260625 Claude

        // @AI-Begin W6tRf 20260708 Claude
        // 连接方式：兜底默认 SID
        dto.setConnectType(config.getConnectType() != null ? config.getConnectType() : "SID");
        // @AI-End W6tRf 20260708 Claude

        // @AI-Begin Uq2Nx 20261009 Claude Code
        // 登录身份：兜底默认 DEFAULT
        dto.setOracleLoginRole(config.getOracleLoginRole() != null ? config.getOracleLoginRole() : "DEFAULT");
        // @AI-End Uq2Nx 20261009 Claude Code

        // 转换动态参数：JSON字符串 -> Map
        if (config.getDynamicParams() != null && !config.getDynamicParams().trim().isEmpty()) {
            try {
                Map<String, String> params = objectMapper.readValue(
                    config.getDynamicParams(),
                    new TypeReference<Map<String, String>>() {}
                );
                dto.setDynamicParams(params);
            } catch (Exception e) {
                log.warn("反序列化动态参数失败", e);
                dto.setDynamicParams(new HashMap<>());
            }
        } else {
            dto.setDynamicParams(new HashMap<>());
        }
        
        return dto;
    }
}

