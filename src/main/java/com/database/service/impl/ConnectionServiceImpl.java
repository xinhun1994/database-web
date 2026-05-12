package com.database.service.impl;

import com.database.dto.ConnectionDTO;
import com.database.dto.ConnectionTestResult;
import com.database.enums.DatabaseType;
import com.database.model.ConnectionConfig;
import com.database.kafka.KafkaClientPropertiesFactory;
import com.database.kafka.KafkaConnectionManager;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.ConnectionService;
import com.database.util.ConnectionManager;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class ConnectionServiceImpl implements ConnectionService {
    
    private final ConnectionConfigRepository repository;
    private final ConnectionManager connectionManager;
    private final KafkaConnectionManager kafkaConnectionManager;
    private final ObjectMapper objectMapper = new ObjectMapper();
    
    @Override
    @Transactional
    public ConnectionConfig save(ConnectionDTO dto) {
        validateConnectionDTO(dto);
        ConnectionConfig config = new ConnectionConfig();
        convertDtoToEntity(dto, config);
        return repository.save(config);
    }
    
    @Override
    @Transactional
    public ConnectionConfig update(Long id, ConnectionDTO dto) {
        validateConnectionDTO(dto);
        ConnectionConfig config = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
        convertDtoToEntity(dto, config);
        kafkaConnectionManager.evict(id);
        return repository.save(config);
    }
    
    @Override
    @Transactional
    public void delete(Long id) {
        repository.deleteById(id);
        connectionManager.closeConnection(id);
        kafkaConnectionManager.evict(id);
    }
    
    @Override
    public ConnectionConfig findById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new RuntimeException("连接配置不存在"));
    }
    
    @Override
    public List<ConnectionConfig> findAll() {
        return repository.findAll();
    }
    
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

    private void validateConnectionDTO(ConnectionDTO dto) {
        DatabaseType dbType = DatabaseType.fromCode(dto.getDatabaseType());
        if (dbType == DatabaseType.REDIS || dbType == DatabaseType.KAFKA) {
            if (dto.getHost() == null || dto.getHost().trim().isEmpty()) {
                throw new RuntimeException("主机地址不能为空");
            }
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
        config.setDatabase(dto.getDatabase() != null ? dto.getDatabase() : "");
        config.setUsername(dto.getUsername() != null ? dto.getUsername() : "");
        config.setPassword(dto.getPassword() != null ? dto.getPassword() : "");
        config.setSchema(dto.getSchema());
        config.setAutoCommit(dto.getAutoCommit() != null ? dto.getAutoCommit() : true);
        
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

