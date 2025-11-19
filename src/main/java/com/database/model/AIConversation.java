package com.database.model;

import lombok.Data;

import javax.persistence.*;
import java.time.LocalDateTime;

/**
 * AI对话记录
 */
@Entity
@Table(name = "ai_conversations")
@Data
public class AIConversation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    
    @Column(name = "user_id")
    private Long userId;
    
    @Column(name = "connection_id")
    private Long connectionId;
    
    @Column(name = "conversation_id", unique = true)
    private String conversationId; // 唯一对话ID
    
    @Column(name = "type")
    private String type; // SQL_GENERATION, CHAT, etc.
    
    @Column(name = "context", columnDefinition = "TEXT")
    private String context; // JSON格式的上下文信息
    
    @Column(name = "created_at")
    private LocalDateTime createdAt;
    
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
    
    @PrePersist
    public void prePersist() {
        createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
    }
    
    @PreUpdate
    public void preUpdate() {
        updatedAt = LocalDateTime.now();
    }
}

