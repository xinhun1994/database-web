package com.database.service.ai.agent;

// @AI-Begin Tm3kK 20261015 Claude Code

import com.database.dto.RedisKeyDTO;
import com.database.dto.RedisKeyListResponse;
import com.database.dto.kafka.KafkaDeleteMessagesResultDto;
import com.database.dto.kafka.KafkaTopicInfoDto;
import com.database.service.AuthorizationService;
import com.database.service.KafkaService;
import com.database.service.RedisService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Redis/Kafka agent 工具：只读自动执行、危险操作逐条审批。
 */
class AgentRedisKafkaToolsTest {

    private RedisService redisService;
    private KafkaService kafkaService;
    private AuthorizationService authorizationService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        redisService = mock(RedisService.class);
        kafkaService = mock(KafkaService.class);
        authorizationService = mock(AuthorizationService.class);
        when(authorizationService.canAccess(any(), anyLong(), any())).thenReturn(true);
    }

    private AgentExecutionContext ctx(String role) {
        AgentIdentity identity = new AgentIdentity("tester", role,
                new UsernamePasswordAuthenticationToken("tester", "n/a",
                        Collections.singletonList(() -> "ROLE_" + role)));
        return new AgentExecutionContext(new AgentTaskState("t1", "tester", 1L), identity, 1L);
    }

    @Test
    @DisplayName("redis_scan_keys 自动执行并返回 key 列表")
    void redisScan() throws Exception {
        RedisKeyDTO key = new RedisKeyDTO();
        key.setKey("user:1");
        key.setType("string");
        RedisKeyListResponse response = new RedisKeyListResponse();
        response.setKeys(Collections.singletonList(key));
        response.setTotal(1L);
        when(redisService.getKeyList(any())).thenReturn(response);

        AgentTool tool = RedisAgentTools.create(redisService, authorizationService, objectMapper)
                .stream().filter(t -> "redis_scan_keys".equals(t.name())).findFirst().orElseThrow();
        AgentToolResult result = tool.execute(objectMapper.readTree("{}"), ctx("QUERY"));

        assertTrue(result.isSuccess());
        assertTrue(result.getModelText().contains("user:1"));
        verify(redisService).getKeyList(any());
    }

    @Test
    @DisplayName("redis_delete_keys：QUERY 拒绝；EXECUTE 批准后执行，拒绝不执行")
    void redisDeleteApproval() throws Exception {
        AgentTool delete = RedisAgentTools.create(redisService, authorizationService, objectMapper)
                .stream().filter(t -> "redis_delete_keys".equals(t.name())).findFirst().orElseThrow();

        AgentToolResult rejectedRole = delete.execute(
                objectMapper.readTree("{\"keys\":[\"a\"]}"), ctx("QUERY"));
        assertFalse(rejectedRole.isSuccess());
        verify(redisService, never()).deleteKeys(any());

        AgentExecutionContext approveCtx = ctx("EXECUTE");
        Thread approver = new Thread(() -> approveNext(approveCtx.getTask(), true));
        approver.start();
        AgentToolResult result = delete.execute(
                objectMapper.readTree("{\"keys\":[\"a\",\"b\"]}"), approveCtx);
        approver.join(2000);

        assertTrue(result.isSuccess());
        verify(redisService).deleteKeys(any());

        AgentExecutionContext rejectCtx = ctx("EXECUTE");
        Thread rejector = new Thread(() -> approveNext(rejectCtx.getTask(), false));
        rejector.start();
        AgentToolResult rejected = delete.execute(
                objectMapper.readTree("{\"keys\":[\"c\"]}"), rejectCtx);
        rejector.join(2000);
        assertTrue(rejected.isSuccess());
        // 拒绝路径不抛错，但仅一次删除（上面的批准）
        verify(redisService, org.mockito.Mockito.times(1)).deleteKeys(any());
    }

    @Test
    @DisplayName("kafka_list_topics 返回主题 JSON")
    void kafkaListTopics() {
        KafkaTopicInfoDto topic = new KafkaTopicInfoDto();
        topic.setName("orders");
        topic.setPartitions(3);
        when(kafkaService.listTopics(1L)).thenReturn(Collections.singletonList(topic));

        AgentTool tool = KafkaAgentTools.create(kafkaService, authorizationService, objectMapper)
                .stream().filter(t -> "kafka_list_topics".equals(t.name())).findFirst().orElseThrow();
        AgentToolResult result = tool.execute(null, ctx("QUERY"));

        assertTrue(result.isSuccess());
        assertTrue(result.getModelText().contains("orders"));
    }

    @Test
    @DisplayName("kafka_delete_messages 经批准后调用删除服务")
    void kafkaDeleteApproval() throws Exception {
        KafkaDeleteMessagesResultDto resultDto = new KafkaDeleteMessagesResultDto();
        resultDto.setSuccessCount(1);
        resultDto.setFailureCount(0);
        when(kafkaService.deleteMessages(anyLong(), eq("orders"), any())).thenReturn(resultDto);

        AgentTool delete = KafkaAgentTools.create(kafkaService, authorizationService, objectMapper)
                .stream().filter(t -> "kafka_delete_messages".equals(t.name())).findFirst().orElseThrow();
        AgentExecutionContext approveCtx = ctx("ADMIN");
        Thread approver = new Thread(() -> approveNext(approveCtx.getTask(), true));
        approver.start();

        AgentToolResult result = delete.execute(objectMapper.readTree(
                "{\"topic\":\"orders\",\"partitions\":[{\"partition\":0,\"beforeOffset\":100}]}"),
                approveCtx);
        approver.join(2000);

        assertTrue(result.isSuccess());
        assertEquals(1, result.getAffectedRows());
        verify(kafkaService).deleteMessages(anyLong(), eq("orders"), any());
    }

    private void approveNext(AgentTaskState task, boolean approved) {
        try {
            long deadline = System.currentTimeMillis() + 3000;
            while (System.currentTimeMillis() < deadline) {
                AgentStep found = task.getEvents().stream()
                        .filter(e -> AgentStep.APPROVAL_REQUIRED.equals(e.getType()))
                        .findFirst().orElse(null);
                if (found != null) {
                    task.completeApproval(found.getStepId(),
                            new AgentApprovalDecision(approved, null));
                    return;
                }
                Thread.sleep(20);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
// @AI-End Tm3kK 20261015 Claude Code
