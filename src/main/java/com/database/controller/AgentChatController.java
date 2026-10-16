package com.database.controller;

// @AI-Begin Dc1xX 20261015 Claude Code

import com.database.annotation.AIEndpoint;
import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.config.AIConfig;
import com.database.dto.ai.AgentChatRequest;
import com.database.dto.ai.AgentDecisionRequest;
import com.database.dto.ai.AgentPollResponse;
import com.database.service.ai.AgentChatService;
import com.database.service.ai.agent.AgentIdentity;
import com.database.service.ai.agent.AgentStep;
import com.database.service.ai.agent.AgentTaskManager;
import com.database.service.ai.agent.AgentTaskState;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.Valid;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Agent 对话：启动任务、轮询步骤事件、写操作人工审批、取消。
 * 路径置于 /api/ai/chat 前缀下以复用传输加密（M4 统一修正前后端匹配规则）。
 */
@RestController
@RequestMapping("/api/ai/chat/agent")
@RequiredArgsConstructor
@Slf4j
@RequireRole({"ADMIN", "EXECUTE", "QUERY"})
public class AgentChatController {

    private final AgentChatService agentChatService;
    private final AgentTaskManager taskManager;
    private final AIConfig aiConfig;

    @PostMapping("/poll/start")
    @AIEndpoint("CHAT")
    public Result<java.util.Map<String, String>> start(@Valid @RequestBody AgentChatRequest request) {
        if (!aiConfig.isAgentEnabled()) {
            log.warn("Agent 功能已禁用，拒绝请求");
            return Result.error("AI Agent 功能已禁用，请联系管理员");
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        AgentIdentity identity = new AgentIdentity(
                authentication.getName(), currentRole(authentication), authentication);

        String taskId = agentChatService.startTask(
                request.getConnectionId(), request.getQuestion(), request.getConversationId(), identity);
        return Result.success(java.util.Collections.singletonMap("taskId", taskId));
    }

    @GetMapping("/poll/{taskId}")
    public Result<AgentPollResponse> poll(@PathVariable String taskId,
                                          @RequestParam(required = false, defaultValue = "-1") Integer afterSeq) {
        AgentTaskState task = ownedTask(taskId);
        if (task == null) {
            return Result.error("任务不存在或已过期");
        }
        AgentPollResponse response = new AgentPollResponse();
        response.setTaskId(taskId);
        // @AI-Begin Dp8aA 20261015 Claude Code
        response.setConversationId(task.getConversationId());
        // @AI-End Dp8aA 20261015 Claude Code
        synchronized (task) {
            response.setStatus(task.getStatus());
            response.setAnswer(task.getAnswer());
            response.setErrorMessage(task.getErrorMessage());
            List<AgentStep> steps = task.eventsAfter(afterSeq == null ? -1 : afterSeq);
            response.setEvents(steps.stream().map(AgentPollResponse.Event::from).collect(Collectors.toList()));
            response.setCompleted(
                    AgentTaskState.COMPLETE.equals(task.getStatus())
                            || AgentTaskState.ERROR.equals(task.getStatus())
                            || AgentTaskState.CANCELLED.equals(task.getStatus()));
        }
        return Result.success(response);
    }

    @PostMapping("/tasks/{taskId}/decision")
    public Result<String> decision(@PathVariable String taskId,
                                   @Valid @RequestBody AgentDecisionRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String role = currentRole(authentication);
        if (!"ADMIN".equals(role) && !"EXECUTE".equals(role)) {
            return Result.error("当前角色无权批准写操作");
        }
        AgentTaskState task = ownedTask(taskId);
        if (task == null) {
            return Result.error("任务不存在或已过期");
        }
        boolean delivered = agentChatService.submitDecision(taskId, authentication.getName(),
                request.getStepId(), request.isApproved(), request.getEditedSql());
        return delivered ? Result.success("ok") : Result.error("待审批动作不存在或已处理");
    }

    @PostMapping("/tasks/{taskId}/cancel")
    public Result<String> cancel(@PathVariable String taskId) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        AgentTaskState task = ownedTask(taskId);
        if (task == null) {
            return Result.error("任务不存在或已过期");
        }
        agentChatService.cancel(taskId, authentication.getName());
        return Result.success("ok");
    }

    // @AI-Begin Dp9aA 20261015 Claude Code
    @GetMapping("/conversations")
    public Result<List<com.database.dto.ai.AgentConversationDTO>> conversations(
            @RequestParam(required = false) Long connectionId) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return Result.success(agentChatService.listConversations(authentication.getName(), connectionId));
    }

    @GetMapping("/conversations/{conversationId}")
    public Result<com.database.dto.ai.AgentConversationHistoryDTO> history(
            @PathVariable String conversationId) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        try {
            return Result.success(agentChatService.getHistory(authentication.getName(), conversationId));
        } catch (SecurityException e) {
            return Result.error("会话不存在或无权访问");
        }
    }
    // @AI-End Dp9aA 20261015 Claude Code

    private AgentTaskState ownedTask(String taskId) {
        AgentTaskState task = taskManager.get(taskId);
        if (task == null) {
            return null;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return task.getUsername().equals(authentication.getName()) ? task : null;
    }

    private String currentRole(Authentication authentication) {
        if (authentication == null || authentication.getAuthorities() == null) {
            return null;
        }
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> a != null && a.startsWith("ROLE_"))
                .map(a -> a.substring("ROLE_".length()))
                .findFirst()
                .orElse(null);
    }
}
// @AI-End Dc1xX 20261015 Claude Code
