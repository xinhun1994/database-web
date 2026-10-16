package com.database.service.ai.agent;

// @AI-Begin Ag4fF 20261015 Claude Code

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.security.core.Authentication;

/**
 * Agent 任务发起人的身份快照：异步线程不继承请求线程的安全上下文，需显式传递。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AgentIdentity {
    private String username;
    /** 角色名（不带 ROLE_ 前缀）：ADMIN / EXECUTE / QUERY */
    private String role;
    /** 请求线程的认证对象，任务线程开始时回填 SecurityContextHolder */
    private transient Authentication authentication;

    public boolean canWrite() {
        return "ADMIN".equals(role) || "EXECUTE".equals(role);
    }
}
// @AI-End Ag4fF 20261015 Claude Code
