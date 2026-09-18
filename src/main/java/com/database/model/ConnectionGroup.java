package com.database.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import javax.persistence.*;
import java.time.LocalDateTime;

/**
 * 连接分组实体
 */
@Entity
@Table(name = "connection_group")
// @AI-Begin Gc5Nw 20260918 Claude
// connection_group_relation 的 LAZY @ManyToOne 会把本类型做成 Hibernate 代理子类。Jackson 按运行时类
// 挑序列化器，会枚举出代理自带的 hibernateLazyInitializer 属性并在 ByteBuddyInterceptor 上抛
// InvalidDefinitionException——即使代理已被 getter 触发初始化也照样失败。这里忽略这两个代理内部属性兜底。
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
// @AI-End Gc5Nw 20260918 Claude
@Data
public class ConnectionGroup {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @Column(nullable = false, unique = true)
    private String name;
    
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

