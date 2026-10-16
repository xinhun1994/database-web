package com.database.service.ai.agent;

// @AI-Begin Ag6hH 20261015 Claude Code

import lombok.Getter;
import lombok.Setter;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 单个 Agent 任务的内存状态：事件日志（append-only）、最终答案、审批闭锁、取消标记。
 */
@Getter
public class AgentTaskState {

    public static final String THINKING = "thinking";
    public static final String WAITING_CONFIRM = "waiting_confirm";
    public static final String COMPLETE = "complete";
    public static final String ERROR = "error";
    public static final String CANCELLED = "cancelled";

    private final String taskId;
    private final String username;
    private final Long connectionId;
    // @AI-Begin Ts5tT 20261015 Claude Code
    /** 所属会话 ID（M2 持久化） */
    @Setter
    private String conversationId;
    // @AI-End Ts5tT 20261015 Claude Code
    private final long createdAtMillis = System.currentTimeMillis();

    @Setter
    private volatile String status = THINKING;
    private final StringBuilder answer = new StringBuilder();
    @Setter
    private volatile String errorMessage;
    private volatile boolean cancelled;

    private final List<AgentStep> events = new CopyOnWriteArrayList<>();
    private final AtomicInteger eventSeq = new AtomicInteger(0);
    private final AtomicInteger stepCounter = new AtomicInteger(0);

    private final Map<String, CompletableFuture<AgentApprovalDecision>> approvals =
            new ConcurrentHashMap<>();

    public AgentTaskState(String taskId, String username, Long connectionId) {
        this.taskId = taskId;
        this.username = username;
        this.connectionId = connectionId;
    }

    /** 追加事件并分配单调序号 */
    public AgentStep appendEvent(AgentStep step) {
        step.setSeq(eventSeq.getAndIncrement());
        events.add(step);
        return step;
    }

    public List<AgentStep> eventsAfter(int afterSeq) {
        return events.stream().filter(e -> e.getSeq() > afterSeq).collect(java.util.stream.Collectors.toList());
    }

    public String nextStepId() {
        return "step-" + stepCounter.incrementAndGet();
    }

    public void appendAnswer(String text) {
        if (text != null) {
            synchronized (answer) {
                answer.append(text);
            }
        }
    }

    public String getAnswer() {
        synchronized (answer) {
            return answer.toString();
        }
    }

    /** 登记一次写操作审批，等待前端决定 */
    public CompletableFuture<AgentApprovalDecision> registerApproval(String stepId) {
        CompletableFuture<AgentApprovalDecision> future = new CompletableFuture<>();
        approvals.put(stepId, future);
        return future;
    }

    /** 前端批准/拒绝回调；返回是否找到待审批动作 */
    public boolean completeApproval(String stepId, AgentApprovalDecision decision) {
        CompletableFuture<AgentApprovalDecision> future = approvals.remove(stepId);
        if (future == null) {
            return false;
        }
        return future.complete(decision);
    }

    /** 任务取消：所有待审批动作按拒绝处理 */
    public void cancel() {
        cancelled = true;
        approvals.values().forEach(f -> f.complete(AgentApprovalDecision.reject()));
        approvals.clear();
    }
}
// @AI-End Ag6hH 20261015 Claude Code
