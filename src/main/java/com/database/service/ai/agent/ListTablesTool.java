package com.database.service.ai.agent;

// @AI-Begin At1lL 20261015 Claude Code

import com.database.service.AuthorizationService;
import com.database.service.ai.SchemaService;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * list_tables：列出当前连接的表（只读元数据，自动执行）。
 */
public class ListTablesTool implements AgentTool {

    private final SchemaService schemaService;
    private final AuthorizationService authorizationService;

    public ListTablesTool(SchemaService schemaService, AuthorizationService authorizationService) {
        this.schemaService = schemaService;
        this.authorizationService = authorizationService;
    }

    @Override
    public String name() {
        return "list_tables";
    }

    @Override
    public String description() {
        return "列出当前数据库连接中的全部表名。操作数据库前应先调用本工具了解有哪些表。";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", new LinkedHashMap<>());
        return schema;
    }

    @Override
    public AgentToolResult execute(JsonNode args, AgentExecutionContext ctx) {
        Long connectionId = ctx.getConnectionId();
        if (!authorizationService.canAccess(ctx.getIdentity().getUsername(), connectionId, "READ")) {
            return AgentToolResult.fail("无权访问该连接");
        }
        AgentStep start = ctx.emitStart(name(), "查看表清单", null, false);
        try {
            List<Map<String, Object>> tables = schemaService.getTables(connectionId);
            StringBuilder names = new StringBuilder();
            for (Map<String, Object> table : tables) {
                Object name = table.get("tableName");
                if (name == null) {
                    name = table.get("name");
                }
                if (name != null) {
                    names.append(name).append('\n');
                }
            }
            AgentToolResult result = AgentToolResult.ok(
                    "{\"tables\":[" + String.join(",",
                            tables.stream()
                                    .map(t -> t.get("tableName") != null
                                            ? quote(String.valueOf(t.get("tableName")))
                                            : t.get("name") != null ? quote(String.valueOf(t.get("name"))) : null)
                                    .filter(java.util.Objects::nonNull)
                                    .toArray(String[]::new)) + "]}");
            result.setText(names.toString().trim());
            result.setStepId(start.getStepId());
            ctx.emitResult(start.getStepId(), name(), AgentStep.SUCCESS, null, false).setText(names.toString().trim());
            return result;
        } catch (Exception e) {
            ctx.emitResult(start.getStepId(), name(), AgentStep.FAILED, null, false)
                    .setErrorMessage(e.getMessage());
            return AgentToolResult.fail("获取表清单失败: " + e.getMessage());
        }
    }

    private static String quote(String text) {
        return "\"" + text.replace("\"", "\\\"") + "\"";
    }
}
// @AI-End At1lL 20261015 Claude Code
