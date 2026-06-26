package com.database.service;

import com.database.dto.SystemSettingsDTO;

public interface SystemSettingsService {
    /**
     * 获取系统设置
     */
    SystemSettingsDTO getSettings();
    
    /**
     * 更新系统设置
     */
    void updateSettings(SystemSettingsDTO dto);
    
    /**
     * 获取SQL执行连接超时时间（毫秒）
     */
    Long getSqlExecutionConnectionTimeout();
    
    /**
     * 获取SQL查询连接超时时间（毫秒）
     */
    Long getSqlQueryConnectionTimeout();

    // @AI-Begin b2N7k 20260512 @@Qoder
    long getKafkaLagWarningThreshold();

    long getKafkaLagCriticalThreshold();
    // @AI-End b2N7k 20260512 @@Qoder

    // @AI-Begin Ss5Gl 20260625 Claude
    /**
     * 按配置键读取 long 型设置，缺失或格式错误时返回默认值。
     */
    long getLong(String key, long defaultValue);
    // @AI-End Ss5Gl 20260625 Claude
}

