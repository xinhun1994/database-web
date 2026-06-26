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
    // @AI-Begin c8M4p 20260512 @@Qoder
    private static final String KEY_KAFKA_LAG_WARNING_THRESHOLD = "kafka.lag.warning.threshold";
    private static final String KEY_KAFKA_LAG_CRITICAL_THRESHOLD = "kafka.lag.critical.threshold";
    private static final long DEFAULT_KAFKA_LAG_WARNING_THRESHOLD = 1000L;
    private static final long DEFAULT_KAFKA_LAG_CRITICAL_THRESHOLD = 10000L;
    // @AI-End c8M4p 20260512 @@Qoder
    
    // 默认值（毫秒）
    private static final Long DEFAULT_SQL_EXECUTION_CONNECTION_TIMEOUT = 60000L; // 60秒
    private static final Long DEFAULT_SQL_QUERY_CONNECTION_TIMEOUT = 60000L; // 60秒
    
    private final SystemSettingsRepository repository;
    
    @Override
    public SystemSettingsDTO getSettings() {
        SystemSettingsDTO dto = new SystemSettingsDTO();
        dto.setSqlExecutionConnectionTimeout(getSqlExecutionConnectionTimeout());
        dto.setSqlQueryConnectionTimeout(getSqlQueryConnectionTimeout());
        // @AI-Begin d5R1t 20260512 @@Qoder
        dto.setKafkaLagWarningThreshold(getKafkaLagWarningThreshold());
        dto.setKafkaLagCriticalThreshold(getKafkaLagCriticalThreshold());
        // @AI-End d5R1t 20260512 @@Qoder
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
        // @AI-Begin e3S6v 20260512 @@Qoder
        if (dto.getKafkaLagWarningThreshold() != null) {
            saveOrUpdateSetting(KEY_KAFKA_LAG_WARNING_THRESHOLD,
                String.valueOf(dto.getKafkaLagWarningThreshold()),
                "Kafka 消费 Lag 告警阈值");
        }
        if (dto.getKafkaLagCriticalThreshold() != null) {
            saveOrUpdateSetting(KEY_KAFKA_LAG_CRITICAL_THRESHOLD,
                String.valueOf(dto.getKafkaLagCriticalThreshold()),
                "Kafka 消费 Lag 严重阈值");
        }
        // @AI-End e3S6v 20260512 @@Qoder
        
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

    // @AI-Begin f7T2w 20260512 @@Qoder
    @Override
    public long getKafkaLagWarningThreshold() {
        return getSettingValue(KEY_KAFKA_LAG_WARNING_THRESHOLD, DEFAULT_KAFKA_LAG_WARNING_THRESHOLD);
    }

    @Override
    public long getKafkaLagCriticalThreshold() {
        return getSettingValue(KEY_KAFKA_LAG_CRITICAL_THRESHOLD, DEFAULT_KAFKA_LAG_CRITICAL_THRESHOLD);
    }
    // @AI-End f7T2w 20260512 @@Qoder

    // @AI-Begin Si5Gl 20260625 Claude
    @Override
    public long getLong(String key, long defaultValue) {
        return getSettingValue(key, defaultValue);
    }
    // @AI-End Si5Gl 20260625 Claude
    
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

