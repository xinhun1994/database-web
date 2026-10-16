package com.database.service.ai.agent;

// @AI-Begin Ag2dD 20261015 Claude Code

import lombok.Data;

import java.util.List;

/**
 * Agent 执行过程中的单个步骤事件（append-only，按 seq 增量下发前端）。
 */
@Data
public class AgentStep {

    public static final String TOOL_START = "tool_start";
    public static final String APPROVAL_REQUIRED = "approval_required";
    public static final String TOOL_RESULT = "tool_result";

    public static final String RUNNING = "running";
    public static final String WAITING_CONFIRM = "waiting_confirm";
    public static final String SUCCESS = "success";
    public static final String FAILED = "failed";
    public static final String REJECTED = "rejected";

    /** 单调递增序号，由任务状态分配 */
    private int seq;
    /** 同一次工具调用在 start/result 两事件间共享 */
    private String stepId;
    /** tool_start / approval_required / tool_result */
    private String type;
    /** 工具名 */
    private String tool;
    /** 给用户看的中文标题 */
    private String title;
    /** 涉及的 SQL（查询/写操作） */
    private String sql;
    /** 是否写操作 */
    private boolean write;
    /** running / waiting_confirm / success / failed / rejected */
    private String status;
    /** 命中的危险规则 */
    private List<String> hitRules;
    /** 预估影响行数 */
    private Long estimatedRows;
    /** 实际影响行数 */
    private Integer affectedRows;
    /** 失败原因 */
    private String errorMessage;
    /** 只读结果预览 */
    private AgentResultPreview preview;
    /** 非 SQL 工具的简要文本输出 */
    private String text;
}
// @AI-End Ag2dD 20261015 Claude Code
