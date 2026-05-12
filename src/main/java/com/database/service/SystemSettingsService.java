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
}

