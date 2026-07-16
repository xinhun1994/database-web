package com.database.model;

import lombok.Data;
import javax.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "connection_config")
@Data
public class ConnectionConfig {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @Column(nullable = false)
    private String name;
    
    @Column(nullable = false)
    private String databaseType;
    
    @Column(nullable = false)
    private String host;
    
    @Column(nullable = false)
    private Integer port;
    
    @Column(nullable = false)
    private String database;
    
    @Column(nullable = false)
    private String username;
    
    @Column(nullable = false)
    private String password;
    
    private String schema;
    
    private Boolean autoCommit = true;

    // @AI-Begin Cf9Ev 20260625 Claude
    /** 环境：DEV/TEST/STAGING/PROD，默认 DEV */
    @Column(length = 16)
    private String env = "DEV";

    /** 写保护模式：NONE/CONFIRM(写需二次确认)/READ_ONLY(禁止写)，默认 NONE */
    @Column(name = "write_protection", length = 16)
    private String writeProtection = "NONE";
    // @AI-End Cf9Ev 20260625 Claude

    // @AI-Begin K3mNq 20260708 Claude
    /** Oracle连接方式：SID 或 SERVICE_NAME，默认 SID（向后兼容） */
    @Column(name = "connect_type", length = 16)
    private String connectType = "SID";
    // @AI-End K3mNq 20260708 Claude

    /**
     * 动态参数配置（JSON格式存储）
     * 格式：{"param1": "value1", "param2": "value2"}
     */
    @Column(name = "dynamic_params", columnDefinition = "TEXT")
    private String dynamicParams;
    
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

