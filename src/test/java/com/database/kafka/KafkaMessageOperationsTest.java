package com.database.kafka;

import com.database.dto.ConnectionDTO;
import com.database.dto.kafka.KafkaDeleteMessagesRequest;
import com.database.dto.kafka.KafkaDeleteMessagesResultDto;
import com.database.dto.kafka.KafkaMessageAuditDto;
import com.database.dto.kafka.KafkaPartitionDeleteSpecDto;
import com.database.enums.DatabaseType;
import com.database.exception.AiServiceException;
import com.database.model.ConnectionConfig;
import com.database.model.KafkaMessageAudit;
import com.database.repository.ConnectionConfigRepository;
import com.database.repository.KafkaMessageAuditRepository;
import com.database.service.ConnectionService;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.DeleteRecordsResult;
import org.apache.kafka.clients.admin.DeletedRecords;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// @AI-Begin t6Wf9 20260909 Claude
@ExtendWith(MockitoExtension.class)
class KafkaMessageOperationsTest {

    private static final long CONNECTION_ID = 7L;
    private static final String TOPIC = "order-events";

    @Mock
    private ConnectionConfigRepository connectionConfigRepository;
    @Mock
    private ConnectionService connectionService;
    @Mock
    private KafkaConnectionManager kafkaConnectionManager;
    @Mock
    private KafkaMessageAuditRepository kafkaMessageAuditRepository;
    @Mock
    private KafkaSearchTaskHolder kafkaSearchTaskHolder;
    @Mock
    private KafkaAsyncSearchRunner kafkaAsyncSearchRunner;
    @Mock
    private AdminClient adminClient;

    private KafkaMessageOperations operations;

    @BeforeEach
    void setUp() {
        operations = new KafkaMessageOperations(
            connectionConfigRepository,
            connectionService,
            kafkaConnectionManager,
            kafkaMessageAuditRepository,
            kafkaSearchTaskHolder,
            kafkaAsyncSearchRunner);
        ConnectionConfig config = new ConnectionConfig();
        config.setId(CONNECTION_ID);
        config.setDatabaseType(DatabaseType.KAFKA.getCode());
        // 不同用例对连接解析/adminClient 的依赖不同，统一使用宽松桩避免严格模式误报
        lenient().when(connectionConfigRepository.findById(CONNECTION_ID)).thenReturn(Optional.of(config));
        lenient().when(connectionService.convertEntityToDto(config)).thenReturn(new ConnectionDTO());
        lenient().when(kafkaConnectionManager.getAdminClient(any(), eq(CONNECTION_ID), anyInt())).thenReturn(adminClient);
    }

    private KafkaPartitionDeleteSpecDto spec(int partition, long beforeOffset) {
        KafkaPartitionDeleteSpecDto s = new KafkaPartitionDeleteSpecDto();
        s.setPartition(partition);
        s.setBeforeOffset(beforeOffset);
        return s;
    }

    private KafkaDeleteMessagesRequest request(String reason, KafkaPartitionDeleteSpecDto... specs) {
        KafkaDeleteMessagesRequest r = new KafkaDeleteMessagesRequest();
        r.setPartitions(List.of(specs));
        r.setReason(reason);
        return r;
    }

    @SuppressWarnings("unchecked")
    private void mockDeleteRecords(Map<Integer, KafkaFuture<DeletedRecords>> futuresByPartition) {
        Map<TopicPartition, KafkaFuture<DeletedRecords>> futures = new HashMap<>();
        futuresByPartition.forEach((p, f) -> futures.put(new TopicPartition(TOPIC, p), f));
        when(adminClient.deleteRecords(any(Map.class))).thenReturn(new DeleteRecordsResult(futures));
    }

    @Test
    void deleteMessages_allSucceed_writesAuditPerPartitionAndReturnsWatermarks() {
        mockDeleteRecords(Map.of(
            0, KafkaFuture.completedFuture(new DeletedRecords(10L)),
            1, KafkaFuture.completedFuture(new DeletedRecords(20L))));

        KafkaDeleteMessagesResultDto result = operations.deleteMessages(
            CONNECTION_ID, TOPIC, request("清理过期消息", spec(0, 10), spec(1, 20)));

        assertEquals(2, result.getSuccessCount());
        assertEquals(0, result.getFailureCount());
        assertEquals(10L, result.getResults().get(0).getLowWatermark());
        assertEquals(20L, result.getResults().get(1).getLowWatermark());

        ArgumentCaptor<KafkaMessageAudit> captor = ArgumentCaptor.forClass(KafkaMessageAudit.class);
        verify(kafkaMessageAuditRepository, times(2)).save(captor.capture());
        List<KafkaMessageAudit> audits = captor.getAllValues();
        assertEquals(0, audits.get(0).getPartitionNum());
        assertEquals(9L, audits.get(0).getOffset());
        assertEquals("清理过期消息", audits.get(0).getReason());
        assertEquals(1, audits.get(1).getPartitionNum());
        assertEquals(19L, audits.get(1).getOffset());
        assertTrue(audits.get(0).getMessageValue().contains("prefix-delete"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void deleteMessages_partialFailure_stillAuditsSucceededPartitionAndThrows() throws Exception {
        KafkaFuture<DeletedRecords> failed = org.mockito.Mockito.mock(KafkaFuture.class);
        when(failed.get(anyLong(), any(TimeUnit.class)))
            .thenThrow(new ExecutionException(new RuntimeException("unknown partition")));
        mockDeleteRecords(Map.of(
            0, KafkaFuture.completedFuture(new DeletedRecords(10L)),
            99, failed));

        AiServiceException ex = assertThrows(AiServiceException.class, () -> operations.deleteMessages(
            CONNECTION_ID, TOPIC, request("部分失败场景", spec(0, 10), spec(99, 5))));
        assertEquals(400, ex.getStatusCode());
        assertTrue(ex.getMessage().contains("分区99"), "异常信息应指明失败分区: " + ex.getMessage());

        // 成功的分区 0 必须留下审计，失败分区不写
        ArgumentCaptor<KafkaMessageAudit> captor = ArgumentCaptor.forClass(KafkaMessageAudit.class);
        verify(kafkaMessageAuditRepository, times(1)).save(captor.capture());
        assertEquals(0, captor.getValue().getPartitionNum());
    }

    @Test
    void deleteMessages_emptyPartitions_throws400WithoutTouchingAdmin() {
        AiServiceException ex = assertThrows(AiServiceException.class, () -> operations.deleteMessages(
            CONNECTION_ID, TOPIC, request("空分区")));
        assertEquals(400, ex.getStatusCode());
        verify(kafkaConnectionManager, never()).getAdminClient(any(), anyLong(), anyInt());
    }

    @Test
    void deleteMessages_nonPositiveBeforeOffset_throws400() {
        AiServiceException ex = assertThrows(AiServiceException.class, () -> operations.deleteMessages(
            CONNECTION_ID, TOPIC, request("非法位点", spec(0, 0))));
        assertEquals(400, ex.getStatusCode());
        verify(kafkaConnectionManager, never()).getAdminClient(any(), anyLong(), anyInt());
    }

    @Test
    void deleteMessages_duplicatePartitions_throws400() {
        AiServiceException ex = assertThrows(AiServiceException.class, () -> operations.deleteMessages(
            CONNECTION_ID, TOPIC, request("重复分区", spec(0, 10), spec(0, 20))));
        assertEquals(400, ex.getStatusCode());
        verify(kafkaConnectionManager, never()).getAdminClient(any(), anyLong(), anyInt());
    }

    @Test
    void deleteMessages_blankReason_throws400() {
        AiServiceException ex = assertThrows(AiServiceException.class, () -> operations.deleteMessages(
            CONNECTION_ID, TOPIC, request("  ", spec(0, 10))));
        assertEquals(400, ex.getStatusCode());
        verify(kafkaConnectionManager, never()).getAdminClient(any(), anyLong(), anyInt());
    }

    @Test
    void listDeleteAudits_withoutTopic_mapsBeforeOffsetAndClampsPage() {
        KafkaMessageAudit audit = new KafkaMessageAudit();
        audit.setId(1L);
        audit.setConnectionId(CONNECTION_ID);
        audit.setTopic(TOPIC);
        audit.setPartitionNum(2);
        audit.setOffset(14L);
        audit.setDeletedBy("admin");
        audit.setReason("清理");
        audit.setDeletedAt(LocalDateTime.of(2026, 9, 9, 10, 0, 0));
        Page<KafkaMessageAudit> page = new PageImpl<>(List.of(audit), PageRequest.of(0, 20), 1);
        when(kafkaMessageAuditRepository
            .findByConnectionIdAndDeletedAtBetweenOrderByDeletedAtDesc(
                eq(CONNECTION_ID), any(), any(), any(Pageable.class)))
            .thenReturn(page);

        Page<KafkaMessageAuditDto> result = operations.listDeleteAudits(
            CONNECTION_ID, null,
            LocalDateTime.of(2026, 9, 1, 0, 0), LocalDateTime.of(2026, 9, 9, 23, 59),
            0, 10_000);

        ArgumentCaptor<Pageable> pgCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(kafkaMessageAuditRepository)
            .findByConnectionIdAndDeletedAtBetweenOrderByDeletedAtDesc(
                eq(CONNECTION_ID), any(), any(), pgCaptor.capture());
        assertEquals(0, pgCaptor.getValue().getPageNumber());
        assertEquals(200, pgCaptor.getValue().getPageSize());
        KafkaMessageAuditDto dto = result.getContent().get(0);
        assertEquals(TOPIC, dto.getTopic());
        assertEquals(2, dto.getPartitionNum());
        assertEquals(14L, dto.getOffset());
        assertEquals(15L, dto.getBeforeOffset());
        assertEquals("admin", dto.getDeletedBy());
        assertEquals("清理", dto.getReason());
    }

    @Test
    void listDeleteAudits_withTopic_usesTopicFilterMethod() {
        Page<KafkaMessageAudit> empty = new PageImpl<>(List.of(), PageRequest.of(0, 20), 0);
        when(kafkaMessageAuditRepository
            .findByConnectionIdAndTopicAndDeletedAtBetweenOrderByDeletedAtDesc(
                eq(CONNECTION_ID), eq(TOPIC), any(), any(), any(Pageable.class)))
            .thenReturn(empty);

        operations.listDeleteAudits(
            CONNECTION_ID, TOPIC,
            LocalDateTime.of(2026, 9, 1, 0, 0), LocalDateTime.of(2026, 9, 9, 23, 59),
            1, 20);

        verify(kafkaMessageAuditRepository)
            .findByConnectionIdAndTopicAndDeletedAtBetweenOrderByDeletedAtDesc(
                eq(CONNECTION_ID), eq(TOPIC), any(), any(), any(Pageable.class));
        verify(kafkaMessageAuditRepository, never())
            .findByConnectionIdAndDeletedAtBetweenOrderByDeletedAtDesc(
                anyLong(), any(), any(), any(Pageable.class));
    }
}
// @AI-End t6Wf9 20260909 Claude
