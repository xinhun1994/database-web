package com.database.service.ai.agent;

// @AI-Begin Ag7iI 20261015 Claude Code

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 工具执行上下文：身份、连接、事件下发与写操作审批挂起。
 */
public class AgentExecutionContext {

    private final AgentTaskState task;
    private final AgentIdentity identity;
    private final Long connectionId;

    public AgentExecutionContext(AgentTaskState task, AgentIdentity identity, Long connectionId) {
        this.task = task;
        this.identity = identity;
        this.connectionId = connectionId;
    }

    public AgentTaskState getTask() {
        return task;
    }

    public AgentIdentity getIdentity() {
        return identity;
    }

    public Long getConnectionId() {
        return connectionId;
    }

    public boolean isCancelled() {
        return task.isCancelled();
    }

    /** 下发工具开始事件 */
    public AgentStep emitStart(String tool, String title, String sql, boolean write) {
        AgentStep step = new AgentStep();
        step.setStepId(task.nextStepId());
        step.setType(AgentStep.TOOL_START);
        step.setTool(tool);
        step.setTitle(title);
        step.setSql(sql);
        step.setWrite(write);
        step.setStatus(AgentStep.RUNNING);
        return task.appendEvent(step);
    }

    /** 下发写操作待审批事件并挂起等待，最多等待 10 分钟 */
    public AgentApprovalDecision awaitWriteApproval(String stepId, String sql,
                                                   List<String> hitRules, Long estimatedRows)
            throws Exception {
        AgentStep step = new AgentStep();
        step.setStepId(stepId);
        step.setType(AgentStep.APPROVAL_REQUIRED);
        step.setTool("write_sql");
        step.setTitle("等待确认写操作");
        step.setSql(sql);
        step.setWrite(true);
        step.setStatus(AgentStep.WAITING_CONFIRM);
        step.setHitRules(hitRules);
        step.setEstimatedRows(estimatedRows);
        task.appendEvent(step);
        task.setStatus(AgentTaskState.WAITING_CONFIRM);

        CompletableFuture<AgentApprovalDecision> future = task.registerApproval(stepId);
        try {
            return future.get(10, TimeUnit.MINUTES);
        } catch (java.util.concurrent.ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            throw new RuntimeException(cause);
        } finally {
            if (!task.isCancelled() && AgentTaskState.WAITING_CONFIRM.equals(task.getStatus())) {
                task.setStatus(AgentTaskState.THINKING);
            }
        }
    }

    /** 下发工具结果事件 */
    public AgentStep emitResult(String stepId, String tool, String status, String sql, boolean write) {
        AgentStep step = new AgentStep();
        step.setStepId(stepId);
        step.setType(AgentStep.TOOL_RESULT);
        step.setTool(tool);
        step.setStatus(status);
        step.setSql(sql);
        step.setWrite(write);
        task.appendEvent(step);
        return step;
    }
}
// @AI-End Ag7iI 20261015 Claude Code
