package com.database.model;

import lombok.Data;

import javax.persistence.*;
import java.time.LocalDateTime;

// @AI-Begin Db1Md 20260625 Claude
/**
 * 看板：归属用户的一组可视化卡片容器。
 */
@Entity
@Table(name = "dashboard", indexes = {
        @Index(name = "idx_dashboard_owner", columnList = "owner_username")
})
@Data
public class Dashboard {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "owner_username", nullable = false, length = 64)
    private String ownerUsername;

    @Column(nullable = false, length = 128)
    private String name;

    @Column(length = 512)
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
// @AI-End Db1Md 20260625 Claude
