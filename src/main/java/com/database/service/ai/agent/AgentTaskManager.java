package com.database.service.ai.agent;

// @AI-Begin At6rR 20261015 Claude Code

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Agent 任务内存注册表（M1）：单节点内存态，终态任务延迟清理；M2 改为持久化。
 */
@Component
public class AgentTaskManager {

    /** 终态任务保留时长，给前端留足最后一次轮询时间 */
    private static final long RETENTION_MINUTES = 10;

    private final Map<String, AgentTaskState> tasks = new ConcurrentHashMap<>();
    private final ScheduledExecutorService cleaner =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread thread = new Thread(r, "agent-task-cleaner");
                thread.setDaemon(true);
                return thread;
            });

    public void register(AgentTaskState task) {
        tasks.put(task.getTaskId(), task);
    }

    public AgentTaskState get(String taskId) {
        return taskId == null ? null : tasks.get(taskId);
    }

    public void scheduleRemoval(String taskId) {
        cleaner.schedule(() -> tasks.remove(taskId), RETENTION_MINUTES, TimeUnit.MINUTES);
    }
}
// @AI-End At6rR 20261015 Claude Code
