package com.database.service.impl;

import com.database.dto.ConnectionDTO;
import com.database.dto.ConnectionTestResult;
import com.database.enums.DatabaseType;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.ConnectionService;
import com.database.util.ConnectionManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class ConnectionServiceImpl implements ConnectionService {
    
    private final ConnectionConfigRepository repository;
    private final ConnectionManager connectionManager;
    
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
        return repository.save(config);
    }
    
    @Override
    @Transactional
    public void delete(Long id) {
        repository.deleteById(id);
        connectionManager.closeConnection(id);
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
        if (dbType != DatabaseType.REDIS) {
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
    }
    
    private void convertDtoToEntity(ConnectionDTO dto, ConnectionConfig config) {
        config.setName(dto.getName());
        config.setDatabaseType(dto.getDatabaseType());
        config.setHost(dto.getHost());
        config.setPort(dto.getPort());
        config.setDatabase(dto.getDatabase() != null ? dto.getDatabase() : "");
        config.setUsername(dto.getUsername() != null ? dto.getUsername() : "");
        config.setPassword(dto.getPassword() != null ? dto.getPassword() : "");
        config.setSchema(dto.getSchema());
        config.setAutoCommit(dto.getAutoCommit() != null ? dto.getAutoCommit() : true);
    }
}

