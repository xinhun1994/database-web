package com.database.dto;

import lombok.Data;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotNull;

/**
 * 系统设置DTO
 */
@Data
public class SystemSettingsDTO {
    /**
     * SQL执行连接超时时间（毫秒）
     * 0表示永不超时
     */
    @NotNull(message = "SQL执行连接超时时间不能为空")
    @Min(value = 0, message = "连接超时时间不能小于0（0表示永不超时）")
    private Long sqlExecutionConnectionTimeout;
    
    /**
     * SQL查询连接超时时间（毫秒）
     * 0表示永不超时
     */
    @NotNull(message = "SQL查询连接超时时间不能为空")
    @Min(value = 0, message = "连接超时时间不能小于0（0表示永不超时）")
    private Long sqlQueryConnectionTimeout;

    // @AI-Begin q9W3n 20260512 @@Qoder
    /**
     * Kafka 消费 Lag 告警阈值（含），默认 1000；为 null 表示更新时不修改该项
     */
    @Min(value = 0, message = "Kafka Lag 告警阈值不能小于0")
    private Long kafkaLagWarningThreshold;

    /**
     * Kafka 消费 Lag 严重阈值（含），默认 10000；为 null 表示更新时不修改该项
     */
    @Min(value = 0, message = "Kafka Lag 严重阈值不能小于0")
    private Long kafkaLagCriticalThreshold;
    // @AI-End q9W3n 20260512 @@Qoder
}

