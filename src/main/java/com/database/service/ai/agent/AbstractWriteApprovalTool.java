package com.database.service.ai.agent;

// @AI-Begin Aw1wW 20261015 Claude Code

import com.fasterxml.jackson.databind.JsonNode;
import lombok.Getter;

import java.util.List;
import java.util.concurrent.TimeoutException;

/**
 * 危险操作工具基类：统一处理写角色校验、WRITE 授权、人工审批挂起与结果事件。
 * 子类只需描述操作、预检参数并在批准后真正执行。
 */
public abstract class AbstractWriteApprovalTool implements AgentTool {

    protected abstract String operationSummary(JsonNode args, AgentExecutionContext ctx);

    /** 执行结果：回灌模型的文本 + 展示给用户的摘要 + 可选影响数量 */
    @Getter
    public static class Outcome {
        private final String modelText;
        private final String displayText;
        private final Integer affectedRows;

        public Outcome(String modelText, String displayText, Integer affectedRows) {
            this.modelText = modelText;
            this.displayText = displayText;
            this.affectedRows = affectedRows;
        }
    }

    /** 预检（参数/资源存在性），返回 null 表示通过，否则为拒绝原因 */
    protected String preCheck(JsonNode args, AgentExecutionContext ctx) {
        return null;
    }

    protected List<String> hitRules(JsonNode args, AgentExecutionContext ctx) {
        return null;
    }

    protected Long estimatedRows(JsonNode args, AgentExecutionContext ctx) {
        return null;
    }

    /** 用户批准后的真正执行 */
    protected abstract Outcome perform(JsonNode args, AgentExecutionContext ctx) throws Exception;

    @Override
    public AgentToolResult execute(JsonNode args, AgentExecutionContext ctx) {
        AgentIdentity identity = ctx.getIdentity();
        if (!identity.canWrite()) {
            return AgentToolResult.fail("当前角色为 QUERY，仅允许只读操作");
        }
        if (!authorization().canAccess(identity.getUsername(), ctx.getConnectionId(), "WRITE")) {
            return AgentToolResult.fail("对该连接没有写权限，操作被拒绝");
        }
        String rejectReason = preCheck(args, ctx);
        if (rejectReason != null) {
            return AgentToolResult.fail(rejectReason);
        }
        String summary;
        try {
            summary = operationSummary(args, ctx);
        } catch (Exception e) {
            return AgentToolResult.fail("参数无效: " + e.getMessage());
        }

        AgentStep start = ctx.emitStart(name(), titleForCard(), summary, true);
        try {
            AgentApprovalDecision decision = ctx.awaitWriteApproval(
                    start.getStepId(), summary, hitRules(args, ctx), estimatedRows(args, ctx));
            if (ctx.isCancelled()) {
                ctx.emitResult(start.getStepId(), name(), AgentStep.FAILED, summary, true)
                        .setErrorMessage("任务已取消");
                return AgentToolResult.fail("任务已取消，未执行操作");
            }
            if (!decision.isApproved()) {
                ctx.emitResult(start.getStepId(), name(), AgentStep.REJECTED, summary, true);
                return AgentToolResult.ok("{\"executed\":false,\"reason\":\"用户拒绝了该操作，未做任何变更\"}");
            }
            Outcome outcome = perform(args, ctx);
            AgentStep resultStep = ctx.emitResult(start.getStepId(), name(),
                    AgentStep.SUCCESS, summary, true);
            resultStep.setText(outcome.getDisplayText());
            if (outcome.getAffectedRows() != null) {
                resultStep.setAffectedRows(outcome.getAffectedRows());
            }
            AgentToolResult result = AgentToolResult.ok(outcome.getModelText());
            result.setStepId(start.getStepId());
            result.setAffectedRows(outcome.getAffectedRows());
            result.setText(outcome.getDisplayText());
            return result;
        } catch (TimeoutException e) {
            ctx.emitResult(start.getStepId(), name(), AgentStep.FAILED, summary, true)
                    .setErrorMessage("等待确认超时（10 分钟），未执行");
            return AgentToolResult.fail("等待用户确认超时，操作未执行");
        } catch (Exception e) {
            String message = e.getMessage() == null ? "操作执行失败" : e.getMessage();
            ctx.emitResult(start.getStepId(), name(), AgentStep.FAILED, summary, true)
                    .setErrorMessage(message);
            return AgentToolResult.fail("操作执行失败: " + message);
        }
    }

    /** 审批卡与步骤条标题，默认用工具描述首段，子类可覆盖 */
    protected String titleForCard() {
        return "请求执行危险操作";
    }

    protected abstract com.database.service.AuthorizationService authorization();
}
// @AI-End Aw1wW 20261015 Claude Code
