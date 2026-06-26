package com.database.model;

import lombok.Data;

import javax.persistence.*;
import java.time.LocalDateTime;

// @AI-Begin Al1Ev 20260625 Claude
/**
 * 统一审计日志：记录登录、连接变更、写 SQL、导出、AI 调用等关键行为。
 */
@Entity
@Table(name = "audit_log", indexes = {
        @Index(name = "idx_audit_username", columnList = "username"),
        @Index(name = "idx_audit_action", columnList = "action"),
        @Index(name = "idx_audit_create_time", columnList = "create_time")
})
@Data
public class AuditLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 操作人用户名 */
    @Column(length = 64)
    private String username;

    /** 操作类型：LOGIN/CONN_CHANGE/WRITE_SQL/EXPORT/AI_CALL/... */
    @Column(nullable = false, length = 32)
    private String action;

    /** 关联连接 ID（可空） */
    @Column(name = "connection_id")
    private Long connectionId;

    /** 操作目标（如表名/连接名，可空） */
    @Column(length = 256)
    private String target;

    /** 明细（如 SQL 文本、参数摘要） */
    @Column(columnDefinition = "TEXT")
    private String detail;

    /** 影响行数（可空） */
    @Column(name = "rows_affected")
    private Long rowsAffected;

    /** 是否成功 */
    @Column(nullable = false)
    private Boolean success = true;

    /** 客户端 IP */
    @Column(length = 64)
    private String ip;

    @Column(name = "create_time")
    private LocalDateTime createTime;

    @PrePersist
    protected void onCreate() {
        createTime = LocalDateTime.now();
    }
}
// @AI-End Al1Ev 20260625 Claude
