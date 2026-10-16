package com.database.service.ai.impl;

// @AI-Begin As8tT 20261015 Claude Code

import com.database.dto.ai.AgentConversationDTO;
import com.database.dto.ai.AgentConversationHistoryDTO;
import com.database.dto.ai.AgentHistoryMessageDTO;
import com.database.dto.ai.LLMRequest;
import com.database.dto.ai.LLMResponse;
import com.database.dto.ai.Message;
import com.database.dto.ai.ToolCall;
import com.database.model.agent.AgentConversation;
import com.database.model.agent.AgentMessageRecord;
import com.database.enums.DatabaseType;
import com.database.model.ConnectionConfig;
import com.database.repository.AgentConversationRepository;
import com.database.repository.AgentMessageRecordRepository;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.AuthorizationService;
import com.database.service.KafkaService;
import com.database.service.QueryService;
import com.database.service.RedisService;
import com.database.service.ai.AgentChatService;
import com.database.service.ai.AIGovernanceService;
import com.database.service.ai.LLMProvider;
import com.database.service.ai.LLMProviderResolver;
import com.database.service.ai.SchemaService;
import com.database.service.ai.agent.AgentExecutionContext;
import com.database.service.ai.agent.AgentIdentity;
import com.database.service.ai.agent.AgentTaskManager;
import com.database.service.ai.agent.AgentTaskState;
import com.database.service.ai.agent.AgentTool;
import com.database.service.ai.agent.AgentToolRegistry;
import com.database.service.ai.agent.AgentToolResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Agent 对话编排：模型决策 → 工具执行 → 结果回填 → 再决策，直到给出最终答复或触达轮次上限。
 */
@Service
@Slf4j
public class AgentChatServiceImpl implements AgentChatService {

    /** 单次任务最大工具轮次，防止模型失控循环 */
    private static final int MAX_TOOL_ROUNDS = 12;

    private final LLMProviderResolver providerResolver;
    private final SchemaService schemaService;
    private final QueryService queryService;
    private final AuthorizationService authorizationService;
    private final ConnectionConfigRepository connectionConfigRepository;
    // @AI-Begin As0uU 20261015 Claude Code
    private final AgentConversationRepository conversationRepository;
    private final AgentMessageRecordRepository messageRecordRepository;
    // @AI-End As0uU 20261015 Claude Code
    private final AgentTaskManager taskManager;
    private final ObjectMapper objectMapper;
    // @AI-Begin As0vV 20261015 Claude Code
    private final RedisService redisService;
    private final KafkaService kafkaService;
    // @AI-End As0vV 20261015 Claude Code
    // @AI-Begin As7vV 20261015 Claude Code
    private final AIGovernanceService governance;
    // @AI-End As7vV 20261015 Claude Code

    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(
            2, 16, 60L, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(200),
            r -> {
                Thread thread = new Thread(r, "db-agent-worker");
                thread.setDaemon(true);
                return thread;
            },
            new ThreadPoolExecutor.AbortPolicy());

    public AgentChatServiceImpl(LLMProviderResolver providerResolver,
                                SchemaService schemaService,
                                QueryService queryService,
                                AuthorizationService authorizationService,
                                ConnectionConfigRepository connectionConfigRepository,
                                AgentConversationRepository conversationRepository,
                                AgentMessageRecordRepository messageRecordRepository,
                                AgentTaskManager taskManager,
                                ObjectMapper objectMapper,
                                // @AI-Begin As1vV 20261015 Claude Code
                                RedisService redisService,
                                KafkaService kafkaService,
                                AIGovernanceService governance
                                // @AI-End As1vV 20261015 Claude Code
                                ) {
        this.providerResolver = providerResolver;
        this.schemaService = schemaService;
        this.queryService = queryService;
        this.authorizationService = authorizationService;
        this.connectionConfigRepository = connectionConfigRepository;
        this.conversationRepository = conversationRepository;
        this.messageRecordRepository = messageRecordRepository;
        this.taskManager = taskManager;
        this.objectMapper = objectMapper;
        // @AI-Begin As2vV 20261015 Claude Code
        this.redisService = redisService;
        this.kafkaService = kafkaService;
        this.governance = governance;
        // @AI-End As2vV 20261015 Claude Code
    }

    @Override
    public String startTask(Long connectionId, String question, String conversationId,
                            AgentIdentity identity) {
        if (connectionId == null) {
            throw new IllegalArgumentException("connectionId不能为空");
        }
        if (question == null || question.trim().isEmpty()) {
            throw new IllegalArgumentException("问题不能为空");
        }
        if (!authorizationService.canAccess(identity.getUsername(), connectionId, "READ")) {
            throw new SecurityException("无权访问该连接");
        }
        ConnectionConfig config = connectionConfigRepository.findById(connectionId)
                .orElseThrow(() -> new IllegalArgumentException("连接配置不存在"));

        // @AI-Begin As1uU 20261015 Claude Code
        // 会话归属校验：传入的 conversationId 必须属于当前用户，否则新建
        AgentConversation conversation = null;
        if (conversationId != null) {
            conversation = conversationRepository
                    .findByConversationIdAndUsername(conversationId, identity.getUsername())
                    .orElse(null);
        }
        boolean newConversation = conversation == null;
        if (newConversation) {
            conversation = new AgentConversation();
            conversation.setConversationId("conv-" + UUID.randomUUID());
            conversation.setUsername(identity.getUsername());
            conversation.setConnectionId(connectionId);
            conversation.setTitle(question.length() > 40 ? question.substring(0, 40) : question);
            conversation = conversationRepository.save(conversation);
        }
        AgentMessageRecord userRecord = new AgentMessageRecord();
        userRecord.setConversationId(conversation.getConversationId());
        userRecord.setUsername(identity.getUsername());
        userRecord.setRole("user");
        userRecord.setContent(question);
        messageRecordRepository.save(userRecord);
        // @AI-End As1uU 20261015 Claude Code

        String taskId = UUID.randomUUID().toString();
        AgentTaskState task = new AgentTaskState(taskId, identity.getUsername(), connectionId);
        // @AI-Begin As2uU 20261015 Claude Code
        task.setConversationId(conversation.getConversationId());
        conversation.setLastTaskId(taskId);
        conversation.setLastTaskStatus(AgentTaskState.THINKING);
        conversationRepository.save(conversation);
        // @AI-End As2uU 20261015 Claude Code
        taskManager.register(task);

        try {
            executor.execute(() -> runWithSecurityContext(task, identity, config, question.trim()));
        } catch (RuntimeException e) {
            task.setStatus(AgentTaskState.ERROR);
            task.setErrorMessage("系统繁忙，agent 任务队列已满，请稍后重试");
            taskManager.scheduleRemoval(taskId);
            throw e;
        }
        return taskId;
    }

    @Override
    public boolean submitDecision(String taskId, String username, String stepId,
                                  boolean approved, String editedSql) {
        AgentTaskState task = taskManager.get(taskId);
        if (task == null || !task.getUsername().equals(username)) {
            return false;
        }
        return task.completeApproval(stepId,
                new com.database.service.ai.agent.AgentApprovalDecision(approved, editedSql));
    }

    @Override
    public boolean cancel(String taskId, String username) {
        AgentTaskState task = taskManager.get(taskId);
        if (task == null || !task.getUsername().equals(username)) {
            return false;
        }
        task.cancel();
        if (!AgentTaskState.COMPLETE.equals(task.getStatus())
                && !AgentTaskState.ERROR.equals(task.getStatus())) {
            task.setStatus(AgentTaskState.CANCELLED);
            task.setErrorMessage("用户已取消任务");
            taskManager.scheduleRemoval(taskId);
        }
        return true;
    }

    // @AI-Begin As9vV 20261015 Claude Code
    @Override
    public List<AgentConversationDTO> listConversations(String username, Long connectionId) {
        List<AgentConversation> conversations = connectionId == null
                ? conversationRepository.findTop20ByUsernameOrderByUpdateTimeDesc(username)
                : conversationRepository
                        .findTop20ByUsernameAndConnectionIdOrderByUpdateTimeDesc(username, connectionId);
        return conversations.stream().map(c -> {
            AgentConversationDTO dto = new AgentConversationDTO();
            dto.setConversationId(c.getConversationId());
            dto.setConnectionId(c.getConnectionId());
            dto.setTitle(c.getTitle());
            dto.setLastTaskId(c.getLastTaskId());
            dto.setLastTaskStatus(c.getLastTaskStatus());
            dto.setUpdateTime(c.getUpdateTime());
            return dto;
        }).collect(java.util.stream.Collectors.toList());
    }

    @Override
    public AgentConversationHistoryDTO getHistory(String username, String conversationId) {
        AgentConversation conversation = conversationRepository
                .findByConversationIdAndUsername(conversationId, username)
                .orElseThrow(() -> new SecurityException("会话不存在或无权访问"));
        AgentConversationDTO conversationDTO = new AgentConversationDTO();
        conversationDTO.setConversationId(conversation.getConversationId());
        conversationDTO.setConnectionId(conversation.getConnectionId());
        conversationDTO.setTitle(conversation.getTitle());
        conversationDTO.setLastTaskId(conversation.getLastTaskId());
        conversationDTO.setLastTaskStatus(conversation.getLastTaskStatus());
        conversationDTO.setUpdateTime(conversation.getUpdateTime());

        List<AgentHistoryMessageDTO> messages = messageRecordRepository
                .findByConversationIdAndUsernameOrderByIdAsc(conversationId, username)
                .stream()
                .map(record -> {
                    AgentHistoryMessageDTO dto = new AgentHistoryMessageDTO();
                    dto.setRole(record.getRole());
                    dto.setContent(record.getContent());
                    dto.setStepsJson(record.getStepsJson());
                    dto.setErrorFlag(record.isErrorFlag());
                    dto.setCreateTime(record.getCreateTime());
                    return dto;
                })
                .collect(java.util.stream.Collectors.toList());

        AgentConversationHistoryDTO history = new AgentConversationHistoryDTO();
        history.setConversation(conversationDTO);
        history.setMessages(messages);
        return history;
    }
    // @AI-End As9vV 20261015 Claude Code

    /** 在工作线程回填请求线程的认证对象，保证 QueryService 审计取到真实操作人 */
    private void runWithSecurityContext(AgentTaskState task, AgentIdentity identity,
                                        ConnectionConfig config, String question) {
        Authentication auth = identity.getAuthentication();
        if (auth != null) {
            SecurityContextHolder.getContext().setAuthentication(auth);
        }
        try {
            runLoop(task, identity, config, question);
        } finally {
            SecurityContextHolder.clearContext();
            taskManager.scheduleRemoval(task.getTaskId());
        }
    }

    private void runLoop(AgentTaskState task, AgentIdentity identity,
                         ConnectionConfig config, String question) {
        try {
            LLMProvider provider = providerResolver.getAvailableProvider();
            if (provider == null) {
                fail(task, "没有可用的AI模型服务，请检查AI模型配置");
                return;
            }

            AgentToolRegistry registry = new AgentToolRegistry(
                    schemaService, queryService, authorizationService, objectMapper,
                    redisService, kafkaService);
            // @AI-Begin As3vV 20261015 Claude Code
            // 按连接类型选择工具组：关系型库走 SQL 工具，Redis/Kafka 各自独立
            DatabaseType databaseType = DatabaseType.fromCode(config.getDatabaseType());
            List<AgentTool> tools = registry.toolsFor(databaseType);
            // @AI-End As3vV 20261015 Claude Code
            AgentExecutionContext ctx =
                    new AgentExecutionContext(task, identity, config.getId());

            List<Message> messages = new ArrayList<>();
            messages.add(new Message("system", buildSystemPrompt(config)));
            // @AI-Begin As3uU 20261015 Claude Code
            // 多轮上下文：从持久化历史回放 user/assistant 文本（本轮问题已随 startTask 落库）
            List<AgentMessageRecord> history = messageRecordRepository
                    .findByConversationIdAndUsernameOrderByIdAsc(
                            task.getConversationId(), identity.getUsername());
            for (AgentMessageRecord record : history) {
                messages.add(new Message(record.getRole(), record.getContent()));
            }
            // @AI-End As3uU 20261015 Claude Code

            for (int round = 1; round <= MAX_TOOL_ROUNDS; round++) {
                if (task.isCancelled()) {
                    task.setStatus(AgentTaskState.CANCELLED);
                    // @AI-Begin As4uU 20261015 Claude Code
                    finalizeTask(task, AgentTaskState.CANCELLED, true);
                    // @AI-End As4uU 20261015 Claude Code
                    return;
                }

                LLMRequest llmRequest = new LLMRequest();
                llmRequest.setMessages(messages);
                llmRequest.setTemperature(0.2);
                llmRequest.setMaxTokens(4000);
                llmRequest.setTools(registry.definitions(tools));
                llmRequest.setToolChoice("auto");

                LLMResponse response;
                long startedAt = System.currentTimeMillis();
                // @AI-Begin As6vV 20261015 Claude Code
                // agent 一轮内可能多次调用模型：每轮都要计入限流并落 AIRequestLog，避免配额放大
                governance.checkRateLimit();
                // @AI-End As6vV 20261015 Claude Code
                try {
                    response = provider.chat(llmRequest);
                    governance.logRequest("CHAT_AGENT",
                            java.util.Collections.singletonMap("connectionId", config.getId()),
                            java.util.Collections.singletonMap(
                                    "toolCalls", response.getToolCalls() == null ? 0 : response.getToolCalls().size()),
                            provider.getName(), System.currentTimeMillis() - startedAt, true, null);
                } catch (RuntimeException e) {
                    governance.logRequest("CHAT_AGENT",
                            java.util.Collections.singletonMap("connectionId", config.getId()),
                            null, provider.getName(),
                            System.currentTimeMillis() - startedAt, false, e.getMessage());
                    throw e;
                }
                List<ToolCall> calls = response.getToolCalls();

                // 不支持 function-calling 的模型：识别 content 内的 JSON 指令降级
                if ((calls == null || calls.isEmpty()) && response.getContent() != null) {
                    ToolCall fallback = parseFallbackDirective(response.getContent(), tools);
                    if (fallback != null) {
                        calls = java.util.Collections.singletonList(fallback);
                    }
                }

                if (calls == null || calls.isEmpty()) {
                    task.appendAnswer(response.getContent() == null ? "" : response.getContent());
                    task.setStatus(AgentTaskState.COMPLETE);
                    // @AI-Begin As5uU 20261015 Claude Code
                    finalizeTask(task, AgentTaskState.COMPLETE, false);
                    // @AI-End As5uU 20261015 Claude Code
                    return;
                }

                messages.add(Message.assistantWithToolCalls(response.getContent(), calls));
                for (ToolCall call : calls) {
                    if (task.isCancelled()) {
                        task.setStatus(AgentTaskState.CANCELLED);
                        // @AI-Begin As6uU 20261015 Claude Code
                        finalizeTask(task, AgentTaskState.CANCELLED, true);
                        // @AI-End As6uU 20261015 Claude Code
                        return;
                    }
                    JsonNode arguments = parseArguments(call);
                    AgentToolResult toolResult =
                            registry.dispatch(call.getFunction().getName(), arguments, ctx, tools);
                    messages.add(Message.tool(call.getId() != null ? call.getId() : UUID.randomUUID().toString(),
                            call.getFunction().getName(), toolResult.getModelText()));
                }
            }
            fail(task, "工具调用次数超过上限（" + MAX_TOOL_ROUNDS + " 轮），请缩小问题范围后重试");
        } catch (Exception e) {
            log.error("Agent 任务执行失败: taskId={}", task.getTaskId(), e);
            fail(task, "Agent 执行失败: " + e.getMessage());
        }
    }

    private void fail(AgentTaskState task, String message) {
        task.setErrorMessage(message);
        task.appendAnswer(message);
        task.setStatus(AgentTaskState.ERROR);
        // @AI-Begin As7uU 20261015 Claude Code
        finalizeTask(task, AgentTaskState.ERROR, true);
        // @AI-End As7uU 20261015 Claude Code
    }

    // @AI-Begin As8uU 20261015 Claude Code
    /** 终态落库：assistant 消息（含步骤 JSON）+ 会话最近任务状态，供刷新后回放/接续 */
    private void finalizeTask(AgentTaskState task, String status, boolean errorFlag) {
        try {
            AgentMessageRecord assistantRecord = new AgentMessageRecord();
            assistantRecord.setConversationId(task.getConversationId());
            assistantRecord.setUsername(task.getUsername());
            assistantRecord.setRole("assistant");
            assistantRecord.setContent(task.getAnswer());
            assistantRecord.setErrorFlag(errorFlag);
            assistantRecord.setStepsJson(objectMapper.writeValueAsString(task.getEvents()));
            messageRecordRepository.save(assistantRecord);

            conversationRepository.findById(task.getConversationId()).ifPresent(conversation -> {
                conversation.setLastTaskId(task.getTaskId());
                conversation.setLastTaskStatus(status);
                conversationRepository.save(conversation);
            });
        } catch (Exception e) {
            log.warn("Agent 终态落库失败（不影响主流程）: {}", e.getMessage());
        }
    }
    // @AI-End As8uU 20261015 Claude Code

    private JsonNode parseArguments(ToolCall call) {
        String raw = call.getFunction().getArguments();
        if (raw == null || raw.trim().isEmpty()) {
            return objectMapper.createObjectNode();
        }
        try {
            return objectMapper.readTree(raw);
        } catch (Exception e) {
            log.warn("工具入参 JSON 解析失败: {}", raw);
            return objectMapper.createObjectNode();
        }
    }

    /** JSON-in-content 降级：从 ```json 围栏或裸 JSON 中识别单次工具指令 */
    private ToolCall parseFallbackDirective(String content, List<AgentTool> tools) {
        try {
            String text = content.trim();
            int fence = text.indexOf("```");
            if (fence >= 0) {
                int start = text.indexOf('\n', fence);
                int end = text.indexOf("```", fence + 3);
                if (start >= 0 && end > start) {
                    text = text.substring(start + 1, end).trim();
                }
            }
            int braceStart = text.indexOf('{');
            int braceEnd = text.lastIndexOf('}');
            if (braceStart < 0 || braceEnd <= braceStart) {
                return null;
            }
            JsonNode node = objectMapper.readTree(text.substring(braceStart, braceEnd + 1));
            String name = node.has("name") ? node.get("name").asText()
                    : node.has("tool") ? node.get("tool").asText() : null;
            if (name == null || tools.stream().noneMatch(t -> t.name().equals(name))) {
                return null;
            }
            JsonNode argsNode = node.has("arguments") ? node.get("arguments")
                    : node.has("args") ? node.get("args") : objectMapper.createObjectNode();
            String arguments = argsNode.isTextual() ? argsNode.asText()
                    : objectMapper.writeValueAsString(argsNode);
            return new ToolCall("fb-" + UUID.randomUUID(), name, arguments);
        } catch (Exception e) {
            return null;
        }
    }

    private String buildSystemPrompt(ConnectionConfig config) {
        // @AI-Begin As4vV 20261015 Claude Code
        DatabaseType databaseType = DatabaseType.fromCode(config.getDatabaseType());
        if (databaseType == DatabaseType.REDIS) {
            return buildRedisSystemPrompt(config);
        }
        if (databaseType == DatabaseType.KAFKA) {
            return buildKafkaSystemPrompt(config);
        }
        // @AI-End As4vV 20261015 Claude Code
        StringBuilder prompt = new StringBuilder();
        prompt.append("你是数据库管理系统内置的 AI 助手（Agent），可以通过工具自主完成用户的数据库任务。\n");
        prompt.append("当前连接：").append(config.getName())
                .append("，数据库类型：").append(config.getDatabaseType()).append("。\n\n");
        prompt.append("工作规则：\n");
        prompt.append("1. 需要了解表结构时先调用 list_tables / describe_table，再生成 SQL；\n");
        prompt.append("2. 查询数据使用 run_select_sql，只能提交单条 SELECT/WITH，结果最多返回 50 行；\n");
        prompt.append("3. 写操作（INSERT/UPDATE/DELETE/DDL）使用 write_sql，系统会要求用户在界面逐条确认后才执行，");
        prompt.append("你不能自行确认，也不要在对话中要求用户口头确认；\n");
        prompt.append("4. 禁止编造查询结果，所有结论必须来自工具返回；一次只提交单条 SQL；\n");
        prompt.append("5. SQL 方言必须符合当前数据库类型；\n");
        prompt.append("6. 拿到足够信息后用简体中文给出最终回答，可使用 Markdown。\n");
        prompt.append("若你的模型不支持 function calling，请仅输出一个 JSON 代码块：")
              .append("{\"name\":\"工具名\",\"arguments\":{...}}。\n\n");
        try {
            String schemaPrompt = schemaService.getSchemaPrompt(config.getId());
            if (schemaPrompt != null && !schemaPrompt.isEmpty()) {
                prompt.append("当前数据库 Schema 信息：\n").append(schemaPrompt).append('\n');
            }
        } catch (Exception e) {
            log.warn("Agent 构建 Schema 提示失败: {}", e.getMessage());
        }
        return prompt.toString();
    }

    // @AI-Begin As5vV 20261015 Claude Code
    private String buildRedisSystemPrompt(ConnectionConfig config) {
        return "你是 Redis 管理助手（Agent），连接：" + config.getName() + "。\n"
                + "可使用工具：redis_scan_keys 浏览 key、redis_get_value 读值；\n"
                + "redis_delete_keys 与 redis_flush_db 为危险操作，系统会要求用户逐条确认，你不能自行确认。\n"
                + "禁止猜测 key 内容，结论必须来自工具返回；拿到足够信息后用简体中文回答。\n"
                + "若模型不支持 function calling，请仅输出 JSON 代码块：{\"name\":\"工具名\",\"arguments\":{...}}。\n";
    }

    private String buildKafkaSystemPrompt(ConnectionConfig config) {
        return "你是 Kafka 管理助手（Agent），连接：" + config.getName() + "。\n"
                + "可使用工具：kafka_list_topics 查主题、kafka_sample_messages 采样消息；\n"
                + "kafka_delete_messages 按位点删除消息为危险操作，系统会要求用户逐条确认，你不能自行确认。\n"
                + "禁止编造消息内容，结论必须来自工具返回；拿到足够信息后用简体中文回答。\n"
                + "若模型不支持 function calling，请仅输出 JSON 代码块：{\"name\":\"工具名\",\"arguments\":{...}}。\n";
    }
    // @AI-End As5vV 20261015 Claude Code
}
// @AI-End As8tT 20261015 Claude Code
