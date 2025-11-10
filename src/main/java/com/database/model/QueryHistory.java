package com.database.model;

import lombok.Data;
import javax.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "query_history")
@Data
public class QueryHistory {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @Column(name = "connection_id", nullable = false)
    private Long connectionId;
    
    @Column(name = "connection_name")
    private String connectionName;
    
    @Column(name = "username", length = 50)
    private String username;
    
    @Column(nullable = false, columnDefinition = "TEXT")
    private String sql;
    
    @Column(name = "sql_type", length = 20)
    private String sqlType; // SELECT, UPDATE, INSERT, DELETE, etc.
    
    @Column(name = "execution_status", length = 20)
    private String executionStatus; // SUCCESS, FAILED
    
    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;
    
    @Column(name = "affected_rows")
    private Integer affectedRows;
    
    @Column(name = "execution_time_ms")
    private Long executionTimeMs;
    
    @Column(name = "create_time")
    private LocalDateTime createTime;
    
    @PrePersist
    protected void onCreate() {
        createTime = LocalDateTime.now();
    }
}

