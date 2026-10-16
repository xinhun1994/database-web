package com.database.service.ai.agent;

// @AI-Begin Ak4fF 20261015 Claude Code

import com.database.dto.kafka.KafkaDeleteMessagesRequest;
import com.database.dto.kafka.KafkaDeleteMessagesResultDto;
import com.database.dto.kafka.KafkaMessageRecordDto;
import com.database.dto.kafka.KafkaMessageSearchPageDto;
import com.database.dto.kafka.KafkaMessageSearchParams;
import com.database.dto.kafka.KafkaPartitionDeleteSpecDto;
import com.database.dto.kafka.KafkaTopicInfoDto;
import com.database.service.AuthorizationService;
import com.database.service.KafkaService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Kafka 工具组：主题列表/消息采样只读自动，按位点删除走人工审批。
 */
public final class KafkaAgentTools {

    private KafkaAgentTools() {
    }

    public static List<AgentTool> create(KafkaService kafkaService,
                                         AuthorizationService authorizationService,
                                         ObjectMapper objectMapper) {
        List<AgentTool> tools = new ArrayList<>();
        tools.add(new ListTopics(kafkaService, authorizationService, objectMapper));
        tools.add(new SampleMessages(kafkaService, authorizationService, objectMapper));
        tools.add(new DeleteMessages(kafkaService, authorizationService));
        return tools;
    }

    private static Map<String, Object> schemaWith(Map<String, Object> props, List<String> required) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", props);
        schema.put("required", required);
        return schema;
    }

    /** kafka_list_topics：列出主题与分区数 */
    static class ListTopics implements AgentTool {
        private final KafkaService kafkaService;
        private final AuthorizationService authorizationService;
        private final ObjectMapper objectMapper;

        ListTopics(KafkaService kafkaService, AuthorizationService authorizationService,
                   ObjectMapper objectMapper) {
            this.kafkaService = kafkaService;
            this.authorizationService = authorizationService;
            this.objectMapper = objectMapper;
        }

        @Override public String name() { return "kafka_list_topics"; }
        @Override public String description() {
            return "列出当前 Kafka 连接的全部主题（含分区数）。无参数。";
        }
        @Override public Map<String, Object> parametersSchema() {
            return schemaWith(new LinkedHashMap<>(), new ArrayList<>());
        }

        @Override
        public AgentToolResult execute(JsonNode args, AgentExecutionContext ctx) {
            if (!authorizationService.canAccess(ctx.getIdentity().getUsername(),
                    ctx.getConnectionId(), "READ")) {
                return AgentToolResult.fail("无权访问该连接");
            }
            AgentStep start = ctx.emitStart(name(), "查看 Kafka 主题", null, false);
            try {
                List<KafkaTopicInfoDto> topics = kafkaService.listTopics(ctx.getConnectionId());
                ArrayNode array = objectMapper.createArrayNode();
                for (KafkaTopicInfoDto topic : topics) {
                    array.addObject().put("name", topic.getName()).put("partitions", topic.getPartitions());
                }
                AgentStep result = ctx.emitResult(start.getStepId(), name(),
                        AgentStep.SUCCESS, null, false);
                result.setText("共 " + topics.size() + " 个主题");
                AgentToolResult toolResult = AgentToolResult.ok(objectMapper.writeValueAsString(array));
                toolResult.setStepId(start.getStepId());
                toolResult.setText("共 " + topics.size() + " 个主题");
                return toolResult;
            } catch (Exception e) {
                ctx.emitResult(start.getStepId(), name(), AgentStep.FAILED, null, false)
                        .setErrorMessage(e.getMessage());
                return AgentToolResult.fail("列出主题失败: " + e.getMessage());
            }
        }
    }

    /** kafka_sample_messages：按主题（可指定分区）采样最近消息 */
    static class SampleMessages implements AgentTool {
        private final KafkaService kafkaService;
        private final AuthorizationService authorizationService;
        private final ObjectMapper objectMapper;

        SampleMessages(KafkaService kafkaService, AuthorizationService authorizationService,
                       ObjectMapper objectMapper) {
            this.kafkaService = kafkaService;
            this.authorizationService = authorizationService;
            this.objectMapper = objectMapper;
        }

        @Override public String name() { return "kafka_sample_messages"; }
        @Override public String description() {
            return "采样查询某个主题的消息（最多 50 条）。参数 topic 必填，partition 可选，limit 可选（默认 20）。";
        }
        @Override public Map<String, Object> parametersSchema() {
            Map<String, Object> props = new LinkedHashMap<>();
            Map<String, Object> topic = new LinkedHashMap<>();
            topic.put("type", "string");
            topic.put("description", "主题名");
            props.put("topic", topic);
            Map<String, Object> partition = new LinkedHashMap<>();
            partition.put("type", "integer");
            partition.put("description", "分区号，可选");
            props.put("partition", partition);
            Map<String, Object> limit = new LinkedHashMap<>();
            limit.put("type", "integer");
            limit.put("description", "返回条数上限，默认 20，最大 50");
            props.put("limit", limit);
            return schemaWith(props, java.util.Collections.singletonList("topic"));
        }

        @Override
        public AgentToolResult execute(JsonNode args, AgentExecutionContext ctx) {
            if (!authorizationService.canAccess(ctx.getIdentity().getUsername(),
                    ctx.getConnectionId(), "READ")) {
                return AgentToolResult.fail("无权访问该连接");
            }
            JsonNode topicNode = args == null ? null : args.get("topic");
            if (topicNode == null || topicNode.asText().trim().isEmpty()) {
                return AgentToolResult.fail("缺少参数 topic");
            }
            String topic = topicNode.asText();
            int limit = args.has("limit") && !args.get("limit").isNull()
                    ? Math.min(50, Math.max(1, args.get("limit").asInt(20))) : 20;

            AgentStep start = ctx.emitStart(name(), "采样 Kafka 消息：" + topic, null, false);
            try {
                KafkaMessageSearchParams params = KafkaMessageSearchParams.builder()
                        .connectionId(ctx.getConnectionId())
                        .topic(topic)
                        .partition(args.has("partition") && !args.get("partition").isNull()
                                ? args.get("partition").asInt() : null)
                        .page(1)
                        .size(limit)
                        .build();
                KafkaMessageSearchPageDto page = kafkaService.searchMessagesSync(params);
                List<KafkaMessageRecordDto> records = page.getRecords();
                String json = objectMapper.writeValueAsString(records);
                AgentStep result = ctx.emitResult(start.getStepId(), name(),
                        AgentStep.SUCCESS, null, false);
                result.setText("返回 " + (records == null ? 0 : records.size()) + " 条消息，共 "
                        + page.getTotal() + " 条");
                AgentToolResult toolResult = AgentToolResult.ok(json);
                toolResult.setStepId(start.getStepId());
                return toolResult;
            } catch (Exception e) {
                ctx.emitResult(start.getStepId(), name(), AgentStep.FAILED, null, false)
                        .setErrorMessage(e.getMessage());
                return AgentToolResult.fail("采样消息失败: " + e.getMessage());
            }
        }
    }

    /** kafka_delete_messages：按位点删除（审批） */
    static class DeleteMessages extends AbstractWriteApprovalTool {
        private final KafkaService kafkaService;
        private final AuthorizationService authorizationService;

        DeleteMessages(KafkaService kafkaService, AuthorizationService authorizationService) {
            this.kafkaService = kafkaService;
            this.authorizationService = authorizationService;
        }

        @Override protected AuthorizationService authorization() { return authorizationService; }
        @Override public String name() { return "kafka_delete_messages"; }
        @Override public String description() {
            return "删除主题中指定分区在 beforeOffset 之前的消息（危险操作，用户确认后执行）。"
                    + "参数 topic 与 partitions（每项含 partition 分区号、beforeOffset 位点）必填。";
        }
        @Override public Map<String, Object> parametersSchema() {
            Map<String, Object> spec = new LinkedHashMap<>();
            spec.put("type", "object");
            spec.put("properties", mapOf(
                    "partition", intProp("分区号"),
                    "beforeOffset", intProp("删除该位点之前的消息")));
            Map<String, Object> partitions = new LinkedHashMap<>();
            partitions.put("type", "array");
            partitions.put("items", spec);
            Map<String, Object> props = new LinkedHashMap<>();
            props.put("topic", strProp("主题名"));
            props.put("partitions", partitions);
            return schemaWith(props, java.util.Arrays.asList("topic", "partitions"));
        }

        @Override
        protected String preCheck(JsonNode args, AgentExecutionContext ctx) {
            JsonNode partitions = args == null ? null : args.get("partitions");
            if (partitions == null || !partitions.isArray() || partitions.size() == 0) {
                return "缺少参数 partitions 或数组为空";
            }
            return null;
        }

        @Override
        protected String operationSummary(JsonNode args, AgentExecutionContext ctx) {
            StringBuilder sb = new StringBuilder("删除主题 ").append(args.get("topic").asText())
                    .append(" 中以下分区的历史消息：");
            for (JsonNode spec : args.get("partitions")) {
                sb.append(" 分区").append(spec.get("partition").asInt())
                        .append(" offset<").append(spec.get("beforeOffset").asLong()).append('；');
            }
            return sb.toString();
        }

        @Override
        protected List<String> hitRules(JsonNode args, AgentExecutionContext ctx) {
            return java.util.Collections.singletonList("KAFKA_DELETE");
        }

        @Override
        protected String titleForCard() { return "请求删除 Kafka 消息"; }

        @Override
        protected Outcome perform(JsonNode args, AgentExecutionContext ctx) {
            List<KafkaPartitionDeleteSpecDto> specs = new ArrayList<>();
            for (JsonNode spec : args.get("partitions")) {
                KafkaPartitionDeleteSpecDto dto = new KafkaPartitionDeleteSpecDto();
                dto.setPartition(spec.get("partition").asInt());
                dto.setBeforeOffset(spec.get("beforeOffset").asLong());
                specs.add(dto);
            }
            KafkaDeleteMessagesRequest request = new KafkaDeleteMessagesRequest();
            request.setPartitions(specs);
            request.setReason("AI 小助手操作（用户已在确认卡批准）");
            KafkaDeleteMessagesResultDto result =
                    kafkaService.deleteMessages(ctx.getConnectionId(), args.get("topic").asText(), request);
            String display = "成功 " + result.getSuccessCount() + " 个分区，失败 "
                    + result.getFailureCount() + " 个";
            return new Outcome(
                    "{\"executed\":true,\"success\":" + result.getSuccessCount()
                            + ",\"failure\":" + result.getFailureCount() + "}",
                    display, result.getSuccessCount());
        }

        private static Map<String, Object> mapOf(String k1, Map<String, Object> v1,
                                                 String k2, Map<String, Object> v2) {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put(k1, v1);
            map.put(k2, v2);
            return map;
        }

        private static Map<String, Object> strProp(String description) {
            Map<String, Object> prop = new LinkedHashMap<>();
            prop.put("type", "string");
            prop.put("description", description);
            return prop;
        }

        private static Map<String, Object> intProp(String description) {
            Map<String, Object> prop = new LinkedHashMap<>();
            prop.put("type", "integer");
            prop.put("description", description);
            return prop;
        }
    }
}
// @AI-End Ak4fF 20261015 Claude Code
