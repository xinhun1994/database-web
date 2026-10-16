package com.database.model.agent;

// @AI-Begin Mc2pJ 20261015 Claude Code

import lombok.Data;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.PrePersist;
import javax.persistence.Table;
import java.time.LocalDateTime;

/**
 * Agent 会话中的一条消息（user/assistant），步骤事件以 JSON 存档供回放。
 */
@Entity
@Table(name = "agent_message")
@Data
public class AgentMessageRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "conversation_id", length = 64, nullable = false)
    private String conversationId;

    @Column(name = "username", length = 100, nullable = false)
    private String username;

    /** user / assistant */
    @Column(name = "role", length = 20, nullable = false)
    private String role;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    /** 该轮工具步骤事件 JSON（仅 assistant） */
    @Column(name = "steps_json", columnDefinition = "TEXT")
    private String stepsJson;

    @Column(name = "error_flag", nullable = false)
    private boolean errorFlag = false;

    @Column(name = "create_time")
    private LocalDateTime createTime;

    @PrePersist
    protected void onCreate() {
        createTime = LocalDateTime.now();
    }
}
// @AI-End Mc2pJ 20261015 Claude Code
