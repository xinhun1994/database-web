package com.database.model;

import lombok.Data;

import javax.persistence.*;
import java.time.LocalDateTime;

/**
 * AI请求日志
 */
@Entity
@Table(name = "ai_request_logs")
@Data
public class AIRequestLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "username")
    private String username;
    
    @Column(name = "request_type")
    private String requestType; // CHAT, SQL_GENERATION, etc.
    
    @Column(name = "request_body", columnDefinition = "TEXT")
    private String requestBody; // JSON
    
    @Column(name = "response_body", columnDefinition = "TEXT")
    private String responseBody; // JSON
    
    @Column(name = "provider")
    private String provider; // doubao, openai, etc.
    
    @Column(name = "response_time")
    private Long responseTime; // 毫秒
    
    @Column(name = "tokens_used")
    private Integer tokensUsed;
    
    @Column(name = "created_at")
    private LocalDateTime createdAt;
    
    @PrePersist
    public void prePersist() {
        createdAt = LocalDateTime.now();
    }
}

