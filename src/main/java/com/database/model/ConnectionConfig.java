package com.database.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import javax.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "connection_config")
// @AI-Begin Gf2Hk 20260918 Claude
// 与 ConnectionGroup 同理：connection_group_relation.connection 是 LAZY @ManyToOne，会把本类型做成
// 代理子类，Jackson 序列化代理时会在 hibernateLazyInitializer/ByteBuddyInterceptor 上报错。
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
// @AI-End Gf2Hk 20260918 Claude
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
    
    // @AI-Begin Cn7Lp 20260918 Claude
    // Kafka / Redis 连接不需要数据库名、用户名、密码（validateConnectionDTO 对这两类只校验 host），
    // 故这三列必须允许为空。反过来说，达梦把空串 '' 视作 NULL，若维持 NOT NULL，
    // 这两类连接一保存就会撞非空约束，H2 上则因不区分两者而看不出问题。
    @Column
    private String database;

    @Column
    private String username;

    @Column
    private String password;
    // @AI-End Cn7Lp 20260918 Claude
    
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

    // @AI-Begin Sn8Vp 20261009 Claude Code
    /** Oracle 登录身份：DEFAULT/SYSDBA/SYSOPER，默认 DEFAULT，仅 Oracle 生效 */
    @Column(name = "oracle_login_role", length = 16)
    private String oracleLoginRole = "DEFAULT";
    // @AI-End Sn8Vp 20261009 Claude Code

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

