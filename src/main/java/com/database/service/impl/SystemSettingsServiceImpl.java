package com.database.service.impl;

import com.database.dto.SystemSettingsDTO;
import com.database.model.SystemSettings;
import com.database.repository.SystemSettingsRepository;
import com.database.service.SystemSettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class SystemSettingsServiceImpl implements SystemSettingsService {
    
    private static final String KEY_SQL_EXECUTION_CONNECTION_TIMEOUT = "sql.execution.connection.timeout";
    private static final String KEY_SQL_QUERY_CONNECTION_TIMEOUT = "sql.query.connection.timeout";
    
    // 默认值（毫秒）
    private static final Long DEFAULT_SQL_EXECUTION_CONNECTION_TIMEOUT = 60000L; // 60秒
    private static final Long DEFAULT_SQL_QUERY_CONNECTION_TIMEOUT = 60000L; // 60秒
    
    private final SystemSettingsRepository repository;
    
    @Override
    public SystemSettingsDTO getSettings() {
        SystemSettingsDTO dto = new SystemSettingsDTO();
        dto.setSqlExecutionConnectionTimeout(getSqlExecutionConnectionTimeout());
        dto.setSqlQueryConnectionTimeout(getSqlQueryConnectionTimeout());
        return dto;
    }
    
    @Override
    @Transactional
    public void updateSettings(SystemSettingsDTO dto) {
        // 更新SQL执行连接超时时间
        saveOrUpdateSetting(KEY_SQL_EXECUTION_CONNECTION_TIMEOUT, 
            String.valueOf(dto.getSqlExecutionConnectionTimeout()),
            "SQL执行连接超时时间（毫秒）");
        
        // 更新SQL查询连接超时时间
        saveOrUpdateSetting(KEY_SQL_QUERY_CONNECTION_TIMEOUT,
            String.valueOf(dto.getSqlQueryConnectionTimeout()),
            "SQL查询连接超时时间（毫秒）");
        
        log.info("系统设置已更新: SQL执行连接超时={}ms, SQL查询连接超时={}ms",
            dto.getSqlExecutionConnectionTimeout(), dto.getSqlQueryConnectionTimeout());
    }
    
    @Override
    public Long getSqlExecutionConnectionTimeout() {
        return getSettingValue(KEY_SQL_EXECUTION_CONNECTION_TIMEOUT, DEFAULT_SQL_EXECUTION_CONNECTION_TIMEOUT);
    }
    
    @Override
    public Long getSqlQueryConnectionTimeout() {
        return getSettingValue(KEY_SQL_QUERY_CONNECTION_TIMEOUT, DEFAULT_SQL_QUERY_CONNECTION_TIMEOUT);
    }
    
    private void saveOrUpdateSetting(String key, String value, String description) {
        Optional<SystemSettings> optional = repository.findByConfigKey(key);
        SystemSettings setting;
        if (optional.isPresent()) {
            setting = optional.get();
            setting.setConfigValue(value);
            if (description != null) {
                setting.setDescription(description);
            }
        } else {
            setting = new SystemSettings();
            setting.setConfigKey(key);
            setting.setConfigValue(value);
            setting.setDescription(description);
        }
        repository.save(setting);
    }
    
    private Long getSettingValue(String key, Long defaultValue) {
        Optional<SystemSettings> optional = repository.findByConfigKey(key);
        if (optional.isPresent()) {
            try {
                return Long.parseLong(optional.get().getConfigValue());
            } catch (NumberFormatException e) {
                log.warn("配置值格式错误，使用默认值: key={}, value={}, defaultValue={}", 
                    key, optional.get().getConfigValue(), defaultValue);
                return defaultValue;
            }
        }
        return defaultValue;
    }
}

