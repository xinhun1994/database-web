package com.database.service.ai.impl;

// @AI-Begin Tl2aA 20261015 Claude Code

import com.database.dto.ai.LLMRequest;
import com.database.dto.ai.LLMResponse;
import com.database.dto.ai.Message;
import com.database.dto.ai.ToolCall;
import com.database.model.ConnectionConfig;
import com.database.model.agent.AgentConversation;
import com.database.model.agent.AgentMessageRecord;
import com.database.repository.AgentConversationRepository;
import com.database.repository.AgentMessageRecordRepository;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.AuthorizationService;
import com.database.service.KafkaService;
import com.database.service.QueryService;
import com.database.service.RedisService;
import com.database.service.ai.LLMProvider;
import com.database.service.ai.LLMProviderResolver;
import com.database.service.ai.SchemaService;
import com.database.service.ai.agent.AgentIdentity;
import com.database.service.ai.agent.AgentStep;
import com.database.service.ai.agent.AgentTaskManager;
import com.database.service.ai.agent.AgentTaskState;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Agent 编排循环：工具调用后回填结果再决策、JSON 指令降级、轮次上限。
 */
class AgentChatLoopTest {

    private LLMProviderResolver resolver;
    private LLMProvider provider;
    private SchemaService schemaService;
    private QueryService queryService;
    private AuthorizationService authorizationService;
    private ConnectionConfigRepository repository;
    private AgentConversationRepository conversationRepository;
    private AgentMessageRecordRepository messageRecordRepository;
    private AgentTaskManager taskManager;
    private AgentChatServiceImpl service;
    private ConnectionConfig connectionConfig;

    @BeforeEach
    void setUp() {
        resolver = mock(LLMProviderResolver.class);
        provider = mock(LLMProvider.class);
        schemaService = mock(SchemaService.class);
        queryService = mock(QueryService.class);
        authorizationService = mock(AuthorizationService.class);
        repository = mock(ConnectionConfigRepository.class);
        conversationRepository = mock(AgentConversationRepository.class);
        messageRecordRepository = mock(AgentMessageRecordRepository.class);
        taskManager = new AgentTaskManager();
        ObjectMapper objectMapper = new ObjectMapper();

        when(conversationRepository.save(any(AgentConversation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(conversationRepository.findByConversationIdAndUsername(any(), any()))
                .thenReturn(Optional.empty());
        when(conversationRepository.findById(any())).thenReturn(Optional.empty());
        when(messageRecordRepository.findByConversationIdAndUsernameOrderByIdAsc(any(), any()))
                .thenReturn(java.util.Collections.emptyList());

        when(resolver.getAvailableProvider()).thenReturn(provider);
        when(authorizationService.canAccess(any(), anyLong(), any())).thenReturn(true);
        when(schemaService.getSchemaPrompt(anyLong())).thenReturn("");

        connectionConfig = new ConnectionConfig();
        connectionConfig.setId(1L);
        connectionConfig.setName("测试库");
        connectionConfig.setDatabaseType("mysql");
        when(repository.findById(1L)).thenReturn(Optional.of(connectionConfig));

        service = new AgentChatServiceImpl(resolver, schemaService, queryService,
                authorizationService, repository, conversationRepository,
                messageRecordRepository, taskManager, objectMapper,
                mock(RedisService.class), mock(KafkaService.class),
                mock(com.database.service.ai.AIGovernanceService.class));
    }

    private AgentIdentity identity() {
        return new AgentIdentity("tester", "QUERY", null);
    }

    private AgentTaskState awaitTerminal(String taskId) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            AgentTaskState task = taskManager.get(taskId);
            if (task != null && (AgentTaskState.COMPLETE.equals(task.getStatus())
                    || AgentTaskState.ERROR.equals(task.getStatus())
                    || AgentTaskState.CANCELLED.equals(task.getStatus()))) {
                return task;
            }
            Thread.sleep(20);
        }
        throw new IllegalStateException("任务未在时限内结束");
    }

    @Test
    @DisplayName("模型调用 list_tables 后给出最终答复")
    void toolCallThenFinalAnswer() throws Exception {
        Map<String, Object> table = new LinkedHashMap<>();
        table.put("tableName", "orders");
        when(schemaService.getTables(1L)).thenReturn(Collections.singletonList(table));

        LLMResponse toolRound = new LLMResponse();
        toolRound.setFinishReason("tool_calls");
        toolRound.setToolCalls(Collections.singletonList(
                new ToolCall("c1", "list_tables", "{}")));
        LLMResponse finalRound = new LLMResponse();
        finalRound.setContent("库里有 orders 表");
        when(provider.chat(any())).thenReturn(toolRound, finalRound);

        String taskId = service.startTask(1L, "有哪些表", null, identity());
        AgentTaskState task = awaitTerminal(taskId);

        assertEquals(AgentTaskState.COMPLETE, task.getStatus());
        assertEquals("库里有 orders 表", task.getAnswer());
        assertTrue(task.getEvents().stream().anyMatch(e -> "list_tables".equals(e.getTool())));
    }

    @Test
    @DisplayName("不支持 tools 的模型可用 JSON 代码块降级调用工具")
    void jsonInContentFallback() throws Exception {
        Map<String, Object> table = new LinkedHashMap<>();
        table.put("tableName", "orders");
        when(schemaService.getTables(1L)).thenReturn(Collections.singletonList(table));

        LLMResponse directive = new LLMResponse();
        directive.setContent("```json\n{\"name\":\"list_tables\",\"arguments\":{}}\n```");
        LLMResponse finalRound = new LLMResponse();
        finalRound.setContent("完成");
        when(provider.chat(any())).thenReturn(directive, finalRound);

        String taskId = service.startTask(1L, "看看表", null, identity());
        AgentTaskState task = awaitTerminal(taskId);

        assertEquals(AgentTaskState.COMPLETE, task.getStatus());
        assertTrue(task.getEvents().stream().anyMatch(e -> "list_tables".equals(e.getTool())));
    }

    @Test
    @DisplayName("模型持续要求工具调用时在 12 轮后终止")
    void maxRoundsTerminatesLoop() throws Exception {
        LLMResponse looping = new LLMResponse();
        looping.setFinishReason("tool_calls");
        looping.setToolCalls(Collections.singletonList(
                new ToolCall("cx", "list_tables", "{}")));
        when(provider.chat(any())).thenReturn(looping);

        String taskId = service.startTask(1L, "一直查", null, identity());
        AgentTaskState task = awaitTerminal(taskId);

        assertEquals(AgentTaskState.ERROR, task.getStatus());
        assertTrue(task.getErrorMessage().contains("上限"));
    }

    @Test
    @DisplayName("续接已有会话时历史消息与本轮问题都进入模型上下文")
    void continueConversationReplaysHistory() throws Exception {
        AgentConversation existing = new AgentConversation();
        existing.setConversationId("conv-1");
        existing.setUsername("tester");
        existing.setConnectionId(1L);
        when(conversationRepository.findByConversationIdAndUsername(eq("conv-1"), eq("tester")))
                .thenReturn(Optional.of(existing));

        AgentMessageRecord oldUser = new AgentMessageRecord();
        oldUser.setRole("user");
        oldUser.setContent("上一轮问题");
        AgentMessageRecord oldAssistant = new AgentMessageRecord();
        oldAssistant.setRole("assistant");
        oldAssistant.setContent("上一轮回答");
        // 本轮新问题先落库再被回放进模型上下文，用内存列表模拟该顺序
        List<AgentMessageRecord> store = new java.util.ArrayList<>(Arrays.asList(oldUser, oldAssistant));
        when(messageRecordRepository.save(any(AgentMessageRecord.class))).thenAnswer(invocation -> {
            store.add(invocation.getArgument(0));
            return invocation.getArgument(0);
        });
        when(messageRecordRepository.findByConversationIdAndUsernameOrderByIdAsc("conv-1", "tester"))
                .thenAnswer(invocation -> new java.util.ArrayList<>(store));

        LLMResponse finalRound = new LLMResponse();
        finalRound.setContent("继续后的回答");
        when(provider.chat(any())).thenReturn(finalRound);

        String taskId = service.startTask(1L, "再问一句", "conv-1", identity());
        awaitTerminal(taskId);

        org.mockito.ArgumentCaptor<LLMRequest> captor =
                org.mockito.ArgumentCaptor.forClass(LLMRequest.class);
        verify(provider).chat(captor.capture());
        List<Message> sentMessages = captor.getValue().getMessages();
        assertTrue(sentMessages.stream().anyMatch(m -> "上一轮问题".equals(m.getContent())));
        assertTrue(sentMessages.stream().anyMatch(m -> "上一轮回答".equals(m.getContent())));
        assertTrue(sentMessages.stream().anyMatch(m -> "再问一句".equals(m.getContent())));
        assertEquals("conv-1", taskManager.get(taskId).getConversationId());
    }
}
// @AI-End Tl2aA 20261015 Claude Code
