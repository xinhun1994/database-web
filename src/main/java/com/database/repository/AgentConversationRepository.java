package com.database.repository;

// @AI-Begin Rc3qK 20261015 Claude Code

import com.database.model.agent.AgentConversation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AgentConversationRepository extends JpaRepository<AgentConversation, String> {

    Optional<AgentConversation> findByConversationIdAndUsername(String conversationId, String username);

    List<AgentConversation> findTop20ByUsernameOrderByUpdateTimeDesc(String username);

    List<AgentConversation> findTop20ByUsernameAndConnectionIdOrderByUpdateTimeDesc(
            String username, Long connectionId);
}
// @AI-End Rc3qK 20261015 Claude Code
