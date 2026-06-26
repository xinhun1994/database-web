package com.database.model;

import lombok.Data;

import javax.persistence.*;
import java.time.LocalDateTime;

// @AI-Begin Ug1Md 20260625 Claude
/**
 * 用户 ↔ 连接/连接组 资源级授权：在全局角色之上做交集，控制对具体连接的 READ/WRITE。
 */
@Entity
@Table(name = "user_connection_grant", indexes = {
        @Index(name = "idx_grant_user", columnList = "user_id")
})
@Data
public class UserConnectionGrant {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** 授权目标类型：CONNECTION 或 GROUP */
    @Column(name = "target_type", nullable = false, length = 16)
    private String targetType;

    @Column(name = "target_id", nullable = false)
    private Long targetId;

    /** 资源级操作权限：READ / WRITE */
    @Column(nullable = false, length = 16)
    private String permission;

    @Column(name = "create_time")
    private LocalDateTime createTime;

    @PrePersist
    protected void onCreate() {
        createTime = LocalDateTime.now();
    }
}
// @AI-End Ug1Md 20260625 Claude
