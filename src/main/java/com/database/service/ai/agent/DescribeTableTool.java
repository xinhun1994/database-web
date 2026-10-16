package com.database.service.ai.agent;

// @AI-Begin At2mM 20261015 Claude Code

import com.database.service.AuthorizationService;
import com.database.service.ai.SchemaService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * describe_table：查询单张表的字段/主键结构（只读元数据，自动执行）。
 */
public class DescribeTableTool implements AgentTool {

    private final SchemaService schemaService;
    private final AuthorizationService authorizationService;
    private final ObjectMapper objectMapper;

    public DescribeTableTool(SchemaService schemaService, AuthorizationService authorizationService,
                             ObjectMapper objectMapper) {
        this.schemaService = schemaService;
        this.authorizationService = authorizationService;
        this.objectMapper = objectMapper;
    }

    @Override
    public String name() {
        return "describe_table";
    }

    @Override
    public String description() {
        return "查看指定表的字段、类型、备注与主键结构。生成 SQL 前应先用本工具确认列名。参数 tableName 为表名。";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        Map<String, Object> tableProp = new LinkedHashMap<>();
        tableProp.put("type", "string");
        tableProp.put("description", "表名");
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("tableName", tableProp);
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", java.util.Collections.singletonList("tableName"));
        return schema;
    }

    @Override
    public AgentToolResult execute(JsonNode args, AgentExecutionContext ctx) {
        Long connectionId = ctx.getConnectionId();
        JsonNode tableNode = args == null ? null : args.get("tableName");
        if (tableNode == null || tableNode.asText().trim().isEmpty()) {
            return AgentToolResult.fail("缺少参数 tableName");
        }
        String tableName = tableNode.asText().trim();
        if (!authorizationService.canAccess(ctx.getIdentity().getUsername(), connectionId, "READ")) {
            return AgentToolResult.fail("无权访问该连接");
        }
        AgentStep start = ctx.emitStart(name(), "查看表结构：" + tableName, null, false);
        try {
            Map<String, Object> structure = schemaService.getTableStructure(connectionId, tableName);
            String json = objectMapper.writeValueAsString(structure);
            AgentToolResult result = AgentToolResult.ok(json);
            result.setStepId(start.getStepId());
            result.setText(tableName + " 表结构已获取");
            ctx.emitResult(start.getStepId(), name(), AgentStep.SUCCESS, null, false)
                    .setText(tableName + " 表结构已获取");
            return result;
        } catch (Exception e) {
            ctx.emitResult(start.getStepId(), name(), AgentStep.FAILED, null, false)
                    .setErrorMessage(e.getMessage());
            return AgentToolResult.fail("获取表结构失败: " + e.getMessage());
        }
    }
}
// @AI-End At2mM 20261015 Claude Code
