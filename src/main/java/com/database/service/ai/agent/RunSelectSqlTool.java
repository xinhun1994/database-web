package com.database.service.ai.agent;

// @AI-Begin At4oO 20261015 Claude Code

import com.database.common.PageResult;
import com.database.dto.QueryDTO;
import com.database.service.AuthorizationService;
import com.database.service.QueryService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * run_select_sql：执行单条只读 SELECT/WITH 查询（自动执行，无需审批）。
 * 多语句与非查询语句在应用层直接拒绝，fail-closed。
 */
public class RunSelectSqlTool implements AgentTool {

    private final QueryService queryService;
    private final AuthorizationService authorizationService;
    private final ObjectMapper objectMapper;

    public RunSelectSqlTool(QueryService queryService, AuthorizationService authorizationService,
                            ObjectMapper objectMapper) {
        this.queryService = queryService;
        this.authorizationService = authorizationService;
        this.objectMapper = objectMapper;
    }

    @Override
    public String name() {
        return "run_select_sql";
    }

    @Override
    public String description() {
        return "在当前数据库连接上执行单条 SELECT/WITH 查询并返回最多 50 行结果。"
                + "只能执行单条只读查询，禁止 INSERT/UPDATE/DELETE/DDL，禁止多条语句。参数 sql 为待执行 SQL。";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        Map<String, Object> sqlProp = new LinkedHashMap<>();
        sqlProp.put("type", "string");
        sqlProp.put("description", "单条 SELECT 或 WITH 查询语句");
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
        String username = ctx.getIdentity().getUsername();

        if (!authorizationService.canAccess(username, connectionId, "READ")) {
            return AgentToolResult.fail("无权访问该连接");
        }
        if (!AgentSqlSafety.isSingleStatement(sql)) {
            return AgentToolResult.fail("仅允许单条语句，检测到多条 SQL");
        }
        if (!AgentSqlSafety.isSelectOnly(sql)) {
            return AgentToolResult.fail("本工具仅允许 SELECT/WITH 查询，写操作请使用 write_sql");
        }

        AgentStep start = ctx.emitStart(name(), "执行查询", sql, false);
        try {
            QueryDTO dto = new QueryDTO();
            dto.setConnectionId(connectionId);
            dto.setSql(sql);
            dto.setCurrent(1);
            dto.setSize(AgentPreviews.MAX_PREVIEW_ROWS);
            PageResult<Map<String, Object>> page = queryService.executeQuery(dto);
            AgentResultPreview preview = AgentPreviews.from(page);
            String modelText = objectMapper.writeValueAsString(preview);

            AgentStep resultStep = ctx.emitResult(start.getStepId(), name(),
                    AgentStep.SUCCESS, sql, false);
            resultStep.setPreview(preview);

            AgentToolResult result = AgentToolResult.ok(modelText);
            result.setStepId(start.getStepId());
            result.setPreview(preview);
            return result;
        } catch (Exception e) {
            String message = e.getMessage() == null ? "查询执行失败" : e.getMessage();
            ctx.emitResult(start.getStepId(), name(), AgentStep.FAILED, sql, false)
                    .setErrorMessage(message);
            return AgentToolResult.fail("查询执行失败: " + message);
        }
    }
}
// @AI-End At4oO 20261015 Claude Code
