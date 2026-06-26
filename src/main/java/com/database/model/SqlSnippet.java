package com.database.model;

import lombok.Data;

import javax.persistence.*;
import java.time.LocalDateTime;

// @AI-Begin Sn1Md 20260625 Claude
/**
 * SQL 收藏/片段/模板：历史是流水、收藏是资产，支持分组、标签、团队共享与参数化占位。
 */
@Entity
@Table(name = "sql_snippet", indexes = {
        @Index(name = "idx_snippet_owner", columnList = "owner_username")
})
@Data
public class SqlSnippet {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "owner_username", nullable = false, length = 64)
    private String ownerUsername;

    @Column(nullable = false, length = 128)
    private String name;

    @Column(columnDefinition = "TEXT")
    private String content;

    /** 逗号分隔标签 */
    @Column(length = 256)
    private String tags;

    @Column(name = "group_name", length = 128)
    private String groupName;

    /** 是否团队共享（共享后他人只读可见） */
    @Column(nullable = false)
    private Boolean shared = false;

    /** 已声明占位名（JSON 数组，如 ["startDate","endDate"]），渲染时仅替换声明占位 */
    @Column(columnDefinition = "TEXT")
    private String params;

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
// @AI-End Sn1Md 20260625 Claude
