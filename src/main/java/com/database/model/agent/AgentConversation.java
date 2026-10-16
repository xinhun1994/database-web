package com.database.model.agent;

// @AI-Begin Mc1oI 20261015 Claude Code

import lombok.Data;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.PrePersist;
import javax.persistence.PreUpdate;
import javax.persistence.Table;
import java.time.LocalDateTime;

/**
 * Agent 会话归属：按用户隔离，记录最近任务以便刷新后接续轮询。
 */
@Entity
@Table(name = "agent_conversation")
@Data
public class AgentConversation {

    @Id
    @Column(name = "conversation_id", length = 64)
    private String conversationId;

    @Column(name = "username", length = 100, nullable = false)
    private String username;

    @Column(name = "connection_id")
    private Long connectionId;

    @Column(name = "title", length = 200)
    private String title;

    @Column(name = "last_task_id", length = 64)
    private String lastTaskId;

    /** thinking / waiting_confirm / complete / error / cancelled */
    @Column(name = "last_task_status", length = 30)
    private String lastTaskStatus;

    @Column(name = "create_time")
    private LocalDateTime createTime;

    @Column(name = "update_time")
    private LocalDateTime updateTime;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        createTime = now;
        updateTime = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updateTime = LocalDateTime.now();
    }
}
// @AI-End Mc1oI 20261015 Claude Code
