package com.database.model;

import lombok.Data;

import javax.persistence.*;
import java.time.LocalDateTime;

// @AI-Begin Sq1Md 20260625 Claude
/**
 * 慢查询日志：执行耗时超过阈值的 SQL 自动记录，供慢查询入口排查。
 */
@Entity
@Table(name = "slow_query_log", indexes = {
        @Index(name = "idx_slow_create_time", columnList = "create_time"),
        @Index(name = "idx_slow_connection", columnList = "connection_id")
})
@Data
public class SlowQueryLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "connection_id")
    private Long connectionId;

    @Column(name = "connection_name", length = 128)
    private String connectionName;

    @Column(columnDefinition = "TEXT")
    private String sql;

    @Column(name = "sql_type", length = 16)
    private String sqlType;

    @Column(name = "execution_time_ms")
    private Long executionTimeMs;

    @Column(length = 64)
    private String username;

    @Column(name = "create_time")
    private LocalDateTime createTime;

    @PrePersist
    protected void onCreate() {
        createTime = LocalDateTime.now();
    }
}
// @AI-End Sq1Md 20260625 Claude
