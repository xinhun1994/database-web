package com.database.model;

import lombok.Data;
import javax.persistence.*;
import java.time.LocalDateTime;

/**
 * 系统设置实体
 * 用于存储系统级别的配置，如连接超时时间等
 */
@Entity
@Table(name = "system_settings")
@Data
public class SystemSettings {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    /**
     * 配置键（唯一）
     */
    @Column(nullable = false, unique = true, length = 100)
    private String configKey;
    
    /**
     * 配置值
     */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String configValue;
    
    /**
     * 配置描述
     */
    @Column(length = 500)
    private String description;
    
    @Column(name = "create_time")
    private LocalDateTime createTime;
    
    @Column(name = "update_time")
    private LocalDateTime updateTime;
    
    @PrePersist
    protected void onCreate() {
        createTime = LocalDateTime.now();
        updateTime = LocalDateTime.now();
    }
    
    @PreUpdate
    protected void onUpdate() {
        updateTime = LocalDateTime.now();
    }
}

