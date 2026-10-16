package com.database.dto.ai;

// @AI-Begin Dq3wW 20261015 Claude Code

import com.database.service.ai.agent.AgentResultPreview;
import com.database.service.ai.agent.AgentStep;
import com.database.service.ai.agent.AgentTaskState;
import lombok.Data;

import java.util.List;

/**
 * Agent 任务轮询响应：状态、最终答案与增量步骤事件。
 */
@Data
public class AgentPollResponse {
    private String taskId;
    // @AI-Begin Dp7aA 20261015 Claude Code
    /** 所属会话 ID，前端据此续接多轮对话 */
    private String conversationId;
    // @AI-End Dp7aA 20261015 Claude Code
    /** thinking / waiting_confirm / complete / error / cancelled */
    private String status;
    private boolean completed;
    private String answer;
    private String errorMessage;
    /** afterSeq 之后的新事件（全量可重放，按 seq 排序） */
    private List<Event> events;

    @Data
    public static class Event {
        private int seq;
        private String stepId;
        private String type;
        private String tool;
        private String title;
        private String sql;
        private boolean write;
        private String statusDetail;
        private List<String> hitRules;
        private Long estimatedRows;
        private Integer affectedRows;
        private String errorMessage;
        private AgentResultPreview preview;
        private String text;

        public static Event from(AgentStep step) {
            Event event = new Event();
            event.setSeq(step.getSeq());
            event.setStepId(step.getStepId());
            event.setType(step.getType());
            event.setTool(step.getTool());
            event.setTitle(step.getTitle());
            event.setSql(step.getSql());
            event.setWrite(step.isWrite());
            event.setStatusDetail(step.getStatus());
            event.setHitRules(step.getHitRules());
            event.setEstimatedRows(step.getEstimatedRows());
            event.setAffectedRows(step.getAffectedRows());
            event.setErrorMessage(step.getErrorMessage());
            event.setPreview(step.getPreview());
            event.setText(step.getText());
            return event;
        }
    }

    public boolean isTerminal() {
        return AgentTaskState.COMPLETE.equals(status)
                || AgentTaskState.ERROR.equals(status)
                || AgentTaskState.CANCELLED.equals(status);
    }
}
// @AI-End Dq3wW 20261015 Claude Code
