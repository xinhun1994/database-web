package com.database.service.ai.agent;

// @AI-Begin Ar5rR 20261015 Claude Code

import com.database.dto.ai.ToolDefinition;
import com.database.enums.DatabaseType;
import com.database.service.AuthorizationService;
import com.database.service.KafkaService;
import com.database.service.QueryService;
import com.database.service.RedisService;
import com.database.service.ai.SchemaService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Agent 工具注册表：按连接类型选择可用工具，并提供模型侧工具定义与按名分发。
 */
public class AgentToolRegistry {

    private final Map<String, AgentTool> relationalTools = new LinkedHashMap<>();
    private final Map<String, AgentTool> redisTools = new LinkedHashMap<>();
    private final Map<String, AgentTool> kafkaTools = new LinkedHashMap<>();

    public AgentToolRegistry(SchemaService schemaService, QueryService queryService,
                             AuthorizationService authorizationService, ObjectMapper objectMapper,
                             RedisService redisService, KafkaService kafkaService) {
        register(relationalTools, new ListTablesTool(schemaService, authorizationService));
        register(relationalTools, new DescribeTableTool(schemaService, authorizationService, objectMapper));
        register(relationalTools, new RunSelectSqlTool(queryService, authorizationService, objectMapper));
        register(relationalTools, new WriteSqlTool(queryService, authorizationService));

        RedisAgentTools.create(redisService, authorizationService, objectMapper)
                .forEach(tool -> register(redisTools, tool));
        KafkaAgentTools.create(kafkaService, authorizationService, objectMapper)
                .forEach(tool -> register(kafkaTools, tool));
    }

    private void register(Map<String, AgentTool> bucket, AgentTool tool) {
        bucket.put(tool.name(), tool);
    }

    public List<AgentTool> toolsFor(DatabaseType type) {
        Map<String, AgentTool> bucket;
        if (type == DatabaseType.REDIS) {
            bucket = redisTools;
        } else if (type == DatabaseType.KAFKA) {
            bucket = kafkaTools;
        } else {
            bucket = relationalTools;
        }
        return new ArrayList<>(bucket.values());
    }

    public List<ToolDefinition> definitions(List<AgentTool> tools) {
        List<ToolDefinition> definitions = new ArrayList<>();
        for (AgentTool tool : tools) {
            definitions.add(new ToolDefinition(tool.name(), tool.description(), tool.parametersSchema()));
        }
        return definitions;
    }

    /** 执行指定工具；未知工具返回错误结果回灌模型 */
    public AgentToolResult dispatch(String name, JsonNode arguments, AgentExecutionContext ctx,
                                   List<AgentTool> tools) {
        AgentTool tool = tools.stream().filter(t -> t.name().equals(name)).findFirst().orElse(null);
        if (tool == null) {
            return AgentToolResult.fail("未知工具（或当前连接类型不支持）: " + name);
        }
        try {
            return tool.execute(arguments, ctx);
        } catch (Exception e) {
            return AgentToolResult.fail("工具执行异常: " + e.getMessage());
        }
    }
}
// @AI-End Ar5rR 20261015 Claude Code
