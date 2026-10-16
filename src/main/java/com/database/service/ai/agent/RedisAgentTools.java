package com.database.service.ai.agent;

// @AI-Begin Ar3eE 20261015 Claude Code

import com.database.dto.RedisDeleteRequest;
import com.database.dto.RedisFlushRequest;
import com.database.dto.RedisKeyListRequest;
import com.database.dto.RedisKeyListResponse;
import com.database.dto.RedisValueDTO;
import com.database.dto.RedisValueRequest;
import com.database.service.AuthorizationService;
import com.database.service.RedisService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Redis 工具组工厂：只读工具自动执行，删除/清库走人工审批。
 */
public final class RedisAgentTools {

    private RedisAgentTools() {
    }

    public static List<AgentTool> create(RedisService redisService,
                                         AuthorizationService authorizationService,
                                         ObjectMapper objectMapper) {
        List<AgentTool> tools = new ArrayList<>();
        tools.add(new ScanKeys(redisService, authorizationService, objectMapper));
        tools.add(new GetValue(redisService, authorizationService, objectMapper));
        tools.add(new DeleteKeys(redisService, authorizationService));
        tools.add(new FlushDb(redisService, authorizationService));
        return tools;
    }

    private static int database(JsonNode args) {
        JsonNode node = args == null ? null : args.get("database");
        return node == null || node.isNull() ? 0 : node.asInt(0);
    }

    private static Map<String, Object> schemaWith(Map<String, Object> extraProps, List<String> required) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", extraProps);
        schema.put("required", required);
        return schema;
    }

    /** redis_scan_keys：按 pattern 浏览 key（默认 *，最多 50 个） */
    static class ScanKeys implements AgentTool {
        private final RedisService redisService;
        private final AuthorizationService authorizationService;
        private final ObjectMapper objectMapper;

        ScanKeys(RedisService redisService, AuthorizationService authorizationService,
                 ObjectMapper objectMapper) {
            this.redisService = redisService;
            this.authorizationService = authorizationService;
            this.objectMapper = objectMapper;
        }

        @Override public String name() { return "redis_scan_keys"; }
        @Override public String description() {
            return "浏览 Redis 指定库（database，默认0）中的 key。参数 pattern 支持通配符（默认 *），最多返回 50 个。";
        }
        @Override public Map<String, Object> parametersSchema() {
            Map<String, Object> props = new LinkedHashMap<>();
            props.put("database", numProp("Redis 库索引，默认 0"));
            props.put("pattern", strProp("通配符，如 user:*，默认 *"));
            return schemaWith(props, new ArrayList<>());
        }

        @Override
        public AgentToolResult execute(JsonNode args, AgentExecutionContext ctx) {
            if (!authorizationService.canAccess(ctx.getIdentity().getUsername(),
                    ctx.getConnectionId(), "READ")) {
                return AgentToolResult.fail("无权访问该连接");
            }
            int database = database(args);
            String pattern = args != null && args.has("pattern") && !args.get("pattern").isNull()
                    ? args.get("pattern").asText() : "*";
            AgentStep start = ctx.emitStart(name(), "浏览 Redis keys：" + pattern, null, false);
            try {
                RedisKeyListRequest request = new RedisKeyListRequest();
                request.setConnectionId(ctx.getConnectionId());
                request.setDatabase(database);
                request.setPattern(pattern);
                request.setPage(1);
                request.setSize(50);
                RedisKeyListResponse response = redisService.getKeyList(request);
                String json = objectMapper.writeValueAsString(response);
                AgentStep result = ctx.emitResult(start.getStepId(), name(),
                        AgentStep.SUCCESS, null, false);
                result.setText("返回 " + (response.getKeys() == null ? 0 : response.getKeys().size()) + " 个 key");
                AgentToolResult toolResult = AgentToolResult.ok(json);
                toolResult.setStepId(start.getStepId());
                toolResult.setText(result.getText());
                return toolResult;
            } catch (Exception e) {
                ctx.emitResult(start.getStepId(), name(), AgentStep.FAILED, null, false)
                        .setErrorMessage(e.getMessage());
                return AgentToolResult.fail("浏览 Redis keys 失败: " + e.getMessage());
            }
        }
    }

    /** redis_get_value：读取单个 key 的值与类型/TTL */
    static class GetValue implements AgentTool {
        private final RedisService redisService;
        private final AuthorizationService authorizationService;
        private final ObjectMapper objectMapper;

        GetValue(RedisService redisService, AuthorizationService authorizationService,
                 ObjectMapper objectMapper) {
            this.redisService = redisService;
            this.authorizationService = authorizationService;
            this.objectMapper = objectMapper;
        }

        @Override public String name() { return "redis_get_value"; }
        @Override public String description() {
            return "读取 Redis 中指定 key 的类型、TTL 与值。参数 database 默认 0，key 必填。";
        }
        @Override public Map<String, Object> parametersSchema() {
            Map<String, Object> props = new LinkedHashMap<>();
            props.put("database", numProp("Redis 库索引，默认 0"));
            props.put("key", strProp("键名"));
            return schemaWith(props, java.util.Collections.singletonList("key"));
        }

        @Override
        public AgentToolResult execute(JsonNode args, AgentExecutionContext ctx) {
            if (!authorizationService.canAccess(ctx.getIdentity().getUsername(),
                    ctx.getConnectionId(), "READ")) {
                return AgentToolResult.fail("无权访问该连接");
            }
            JsonNode keyNode = args == null ? null : args.get("key");
            if (keyNode == null || keyNode.asText().trim().isEmpty()) {
                return AgentToolResult.fail("缺少参数 key");
            }
            AgentStep start = ctx.emitStart(name(), "读取 Redis key：" + keyNode.asText(), null, false);
            try {
                RedisValueRequest request = new RedisValueRequest();
                request.setConnectionId(ctx.getConnectionId());
                request.setDatabase(database(args));
                request.setKey(keyNode.asText());
                RedisValueDTO value = redisService.getValue(request);
                String json = objectMapper.writeValueAsString(value);
                ctx.emitResult(start.getStepId(), name(), AgentStep.SUCCESS, null, false);
                AgentToolResult toolResult = AgentToolResult.ok(json);
                toolResult.setStepId(start.getStepId());
                return toolResult;
            } catch (Exception e) {
                ctx.emitResult(start.getStepId(), name(), AgentStep.FAILED, null, false)
                        .setErrorMessage(e.getMessage());
                return AgentToolResult.fail("读取 key 失败: " + e.getMessage());
            }
        }
    }

    /** redis_delete_keys：删除 key（审批） */
    static class DeleteKeys extends AbstractWriteApprovalTool {
        private final RedisService redisService;
        private final AuthorizationService authorizationService;

        DeleteKeys(RedisService redisService, AuthorizationService authorizationService) {
            this.redisService = redisService;
            this.authorizationService = authorizationService;
        }

        @Override protected AuthorizationService authorization() { return authorizationService; }
        @Override public String name() { return "redis_delete_keys"; }
        @Override public String description() {
            return "删除 Redis 中的一个或多个 key（危险操作，用户确认后执行）。参数 keys 为键名数组。";
        }
        @Override public Map<String, Object> parametersSchema() {
            Map<String, Object> arrayItems = new LinkedHashMap<>();
            arrayItems.put("type", "string");
            Map<String, Object> keysType = new LinkedHashMap<>();
            keysType.put("type", "array");
            keysType.put("items", arrayItems);
            keysType.put("description", "待删除的键名");
            Map<String, Object> props = new LinkedHashMap<>();
            props.put("database", numProp("Redis 库索引，默认 0"));
            props.put("keys", keysType);
            return schemaWith(props, java.util.Collections.singletonList("keys"));
        }

        @Override
        protected String preCheck(JsonNode args, AgentExecutionContext ctx) {
            JsonNode keys = args == null ? null : args.get("keys");
            if (keys == null || !keys.isArray() || keys.size() == 0) {
                return "缺少参数 keys 或数组为空";
            }
            return null;
        }

        @Override
        protected String operationSummary(JsonNode args, AgentExecutionContext ctx) {
            StringBuilder sb = new StringBuilder();
            sb.append("删除 Redis db").append(database(args)).append(" 的 key：");
            for (JsonNode key : args.get("keys")) {
                sb.append(key.asText()).append(' ');
            }
            return sb.toString().trim();
        }

        @Override
        protected String titleForCard() { return "请求删除 Redis key"; }

        @Override
        protected Outcome perform(JsonNode args, AgentExecutionContext ctx) {
            List<String> keys = new ArrayList<>();
            for (JsonNode key : args.get("keys")) {
                keys.add(key.asText());
            }
            RedisDeleteRequest request = new RedisDeleteRequest();
            request.setConnectionId(ctx.getConnectionId());
            request.setDatabase(database(args));
            request.setKeys(keys);
            redisService.deleteKeys(request);
            String display = "已删除 " + keys.size() + " 个 key";
            return new Outcome("{\"executed\":true,\"deleted\":" + keys.size() + "}", display, keys.size());
        }
    }

    /** redis_flush_db：清空库（高危审批） */
    static class FlushDb extends AbstractWriteApprovalTool {
        private final RedisService redisService;
        private final AuthorizationService authorizationService;

        FlushDb(RedisService redisService, AuthorizationService authorizationService) {
            this.redisService = redisService;
            this.authorizationService = authorizationService;
        }

        @Override protected AuthorizationService authorization() { return authorizationService; }
        @Override public String name() { return "redis_flush_db"; }
        @Override public String description() {
            return "清空 Redis 指定 database 的全部 key（极高危，必须用户确认）。参数 database 默认 0。";
        }
        @Override public Map<String, Object> parametersSchema() {
            Map<String, Object> props = new LinkedHashMap<>();
            props.put("database", numProp("Redis 库索引，默认 0"));
            return schemaWith(props, new ArrayList<>());
        }

        @Override
        protected String operationSummary(JsonNode args, AgentExecutionContext ctx) {
            return "清空 Redis db" + database(args) + " 的全部 key";
        }

        @Override
        protected List<String> hitRules(JsonNode args, AgentExecutionContext ctx) {
            return java.util.Collections.singletonList("FLUSHDB");
        }

        @Override
        protected String titleForCard() { return "请求清空 Redis 库"; }

        @Override
        protected Outcome perform(JsonNode args, AgentExecutionContext ctx) {
            RedisFlushRequest request = new RedisFlushRequest();
            request.setConnectionId(ctx.getConnectionId());
            request.setDatabase(database(args));
            redisService.flushDatabase(request);
            return new Outcome("{\"executed\":true,\"flushed\":true}", "库已清空", null);
        }
    }

    private static Map<String, Object> strProp(String description) {
        Map<String, Object> prop = new LinkedHashMap<>();
        prop.put("type", "string");
        prop.put("description", description);
        return prop;
    }

    private static Map<String, Object> numProp(String description) {
        Map<String, Object> prop = new LinkedHashMap<>();
        prop.put("type", "integer");
        prop.put("description", description);
        return prop;
    }
}
// @AI-End Ar3eE 20261015 Claude Code
