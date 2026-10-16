package com.database.repository;

// @AI-Begin Rc4rL 20261015 Claude Code

import com.database.model.agent.AgentMessageRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AgentMessageRecordRepository extends JpaRepository<AgentMessageRecord, Long> {

    List<AgentMessageRecord> findByConversationIdAndUsernameOrderByIdAsc(
            String conversationId, String username);
}
// @AI-End Rc4rL 20261015 Claude Code
