package com.database.service.ai.agent;

// @AI-Begin At5pP 20261015 Claude Code

import com.database.dto.GuardResult;
import com.database.dto.QueryDTO;
import com.database.service.AuthorizationService;
import com.database.service.QueryService;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeoutException;

/**
 * write_sql：执行写操作（DML/DDL）。
 * 与只读工具不同，任何写操作都必须在前端确认卡上由真实用户逐条批准后才会执行，
 * 模型自身无法跳过审批；QUERY 角色与无 WRITE 授权的用户直接拒绝。
 */
public class WriteSqlTool implements AgentTool {

    private final QueryService queryService;
    private final AuthorizationService authorizationService;

    public WriteSqlTool(QueryService queryService, AuthorizationService authorizationService) {
        this.queryService = queryService;
        this.authorizationService = authorizationService;
    }

    @Override
    public String name() {
        return "write_sql";
    }

    @Override
    public String description() {
        return "在当前数据库连接上执行单条写操作（INSERT/UPDATE/DELETE/DDL 等）。"
                + "调用后系统会先做危险预检并要求用户在界面对 SQL 逐条确认，用户批准后才真正执行，"
                + "你不能假设它一定成功。禁止一次提交多条语句。参数 sql 为待执行 SQL。";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        Map<String, Object> sqlProp = new LinkedHashMap<>();
        sqlProp.put("type", "string");
        sqlProp.put("description", "单条 INSERT/UPDATE/DELETE/DDL 语句");
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("sql", sqlProp);
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", java.util.Collections.singletonList("sql"));
        return schema;
    }

    @Override
    public AgentToolResult execute(JsonNode args, AgentExecutionContext ctx) {
        JsonNode sqlNode = args == null ? null : args.get("sql");
        if (sqlNode == null || sqlNode.asText().trim().isEmpty()) {
            return AgentToolResult.fail("缺少参数 sql");
        }
        String sql = sqlNode.asText().trim();
        Long connectionId = ctx.getConnectionId();
        AgentIdentity identity = ctx.getIdentity();

        if (!identity.canWrite()) {
            return AgentToolResult.fail("当前角色为 QUERY，仅允许只读查询，不能执行写操作");
        }
        if (!authorizationService.canAccess(identity.getUsername(), connectionId, "WRITE")) {
            return AgentToolResult.fail("对该连接没有写权限，写操作被拒绝");
        }
        if (!AgentSqlSafety.isSingleStatement(sql)) {
            return AgentToolResult.fail("仅允许单条语句，检测到多条 SQL");
        }

        QueryDTO inspectDto = new QueryDTO();
        inspectDto.setConnectionId(connectionId);
        inspectDto.setSql(sql);
        GuardResult guard;
        try {
            guard = queryService.inspect(inspectDto);
        } catch (Exception e) {
            return AgentToolResult.fail("写前预检失败（已阻止执行）: " + e.getMessage());
        }
        if (guard.isBlocked()) {
            return AgentToolResult.fail("该连接为只读连接，写操作被拦截: " + guard.getHitRules());
        }

        AgentStep start = ctx.emitStart(name(), "请求执行写操作", sql, true);
        try {
            AgentApprovalDecision decision = ctx.awaitWriteApproval(
                    start.getStepId(), sql, guard.getHitRules(), guard.getEstimatedRows());

            if (ctx.isCancelled()) {
                ctx.emitResult(start.getStepId(), name(), AgentStep.FAILED, sql, true)
                        .setErrorMessage("任务已取消");
                return AgentToolResult.fail("任务已取消，未执行写操作");
            }
            if (!decision.isApproved()) {
                ctx.emitResult(start.getStepId(), name(), AgentStep.REJECTED, sql, true);
                return AgentToolResult.ok("{\"executed\":false,\"reason\":\"用户拒绝了该写操作，未做任何变更\"}");
            }

            String finalSql = sql;
            if (decision.getEditedSql() != null && !decision.getEditedSql().trim().isEmpty()) {
                finalSql = decision.getEditedSql().trim();
                if (!AgentSqlSafety.isSingleStatement(finalSql)) {
                    throw new IllegalArgumentException("编辑后的 SQL 包含多条语句，已阻止执行");
                }
                QueryDTO reInspect = new QueryDTO();
                reInspect.setConnectionId(connectionId);
                reInspect.setSql(finalSql);
                GuardResult reGuard = queryService.inspect(reInspect);
                if (reGuard.isBlocked()) {
                    throw new IllegalArgumentException("编辑后的 SQL 命中只读拦截: " + reGuard.getHitRules());
                }
            }

            QueryDTO executeDto = new QueryDTO();
            executeDto.setConnectionId(connectionId);
            executeDto.setSql(finalSql);
            // 人工已在确认卡逐条批准，携带 confirmed 放行二次确认
            executeDto.setConfirmed(true);
            int affectedRows = queryService.executeUpdate(executeDto);

            AgentStep resultStep = ctx.emitResult(start.getStepId(), name(),
                    AgentStep.SUCCESS, finalSql, true);
            resultStep.setAffectedRows(affectedRows);

            AgentToolResult result = AgentToolResult.ok(
                    "{\"executed\":true,\"affectedRows\":" + affectedRows + "}");
            result.setStepId(start.getStepId());
            result.setAffectedRows(affectedRows);
            return result;
        } catch (TimeoutException e) {
            ctx.emitResult(start.getStepId(), name(), AgentStep.FAILED, sql, true)
                    .setErrorMessage("等待确认超时（10 分钟），未执行");
            return AgentToolResult.fail("等待用户确认超时，写操作未执行");
        } catch (Exception e) {
            String message = e.getMessage() == null ? "写操作执行失败" : e.getMessage();
            ctx.emitResult(start.getStepId(), name(), AgentStep.FAILED, sql, true)
                    .setErrorMessage(message);
            return AgentToolResult.fail("写操作执行失败: " + message);
        }
    }
}
// @AI-End At5pP 20261015 Claude Code
