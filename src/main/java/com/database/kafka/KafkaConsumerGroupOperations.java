package com.database.kafka;

import com.database.dto.ConnectionDTO;
import com.database.dto.kafka.KafkaConsumerGroupSummaryDto;
import com.database.dto.kafka.KafkaConsumerMemberDto;
import com.database.dto.kafka.KafkaHistorySummaryBucketDto;
import com.database.dto.kafka.KafkaPartitionLagDto;
import com.database.enums.DatabaseType;
import com.database.exception.AiServiceException;
import com.database.model.ConnectionConfig;
import com.database.model.KafkaConsumeHistory;
import com.database.repository.ConnectionConfigRepository;
import com.database.repository.KafkaConsumeHistoryRepository;
import com.database.service.ConnectionService;
import com.database.service.SystemSettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.ConsumerGroupDescription;
import org.apache.kafka.clients.admin.ConsumerGroupListing;
import org.apache.kafka.clients.admin.ListConsumerGroupOffsetsResult;
import org.apache.kafka.clients.admin.ListOffsetsResult;
import org.apache.kafka.clients.admin.MemberDescription;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

// @AI-Begin Kc3Ty 20260918 Claude
// 移除 java.sql.Timestamp 导入：聚合查询改用 LocalDateTime 参数后不再使用
// @AI-End Kc3Ty 20260918 Claude
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 消费者组、Lag、消费历史采集与查询。
 */
@Component
@RequiredArgsConstructor
@Slf4j
// @AI-Begin u3V8w 20260512 @@Qoder
public class KafkaConsumerGroupOperations {

    private static final int ADMIN_TIMEOUT_SEC = 45;

    private final ConnectionConfigRepository connectionConfigRepository;
    private final ConnectionService connectionService;
    private final KafkaConnectionManager kafkaConnectionManager;
    private final KafkaConsumeHistoryRepository consumeHistoryRepository;
    private final SystemSettingsService systemSettingsService;

    public List<KafkaConsumerGroupSummaryDto> listConsumerGroups(long connectionId) {
        AdminClient admin = admin(connectionId);
        try {
            Collection<ConsumerGroupListing> groups = admin.listConsumerGroups().all().get(ADMIN_TIMEOUT_SEC, TimeUnit.SECONDS);
            List<String> ids = groups.stream().map(ConsumerGroupListing::groupId).sorted().collect(Collectors.toList());
            if (ids.isEmpty()) {
                return Collections.emptyList();
            }
            Map<String, ConsumerGroupDescription> desc = admin.describeConsumerGroups(ids).all()
                .get(ADMIN_TIMEOUT_SEC, TimeUnit.SECONDS);
            List<KafkaConsumerGroupSummaryDto> out = new ArrayList<>();
            for (String gid : ids) {
                ConsumerGroupDescription d = desc.get(gid);
                if (d == null) {
                    continue;
                }
                KafkaConsumerGroupSummaryDto s = new KafkaConsumerGroupSummaryDto();
                s.setGroupId(gid);
                s.setState(d.state() != null ? d.state().name() : "UNKNOWN");
                s.setMembers(d.members() != null ? d.members().size() : 0);
                Set<String> topics = new HashSet<>();
                if (d.members() != null) {
                    for (MemberDescription md : d.members()) {
                        if (md.assignment() != null && md.assignment().topicPartitions() != null) {
                            for (TopicPartition tp : md.assignment().topicPartitions()) {
                                topics.add(tp.topic());
                            }
                        }
                    }
                }
                s.setTopics(new ArrayList<>(topics));
                out.add(s);
            }
            return out;
        } catch (Exception e) {
            log.error("listConsumerGroups failed", e);
            throw new AiServiceException(400, "无法连接到 Kafka 集群: " + e.getMessage());
        }
    }

    public List<KafkaPartitionLagDto> getConsumerGroupOffsets(long connectionId, String groupId, boolean recordHistory) {
        List<KafkaPartitionLagDto> rows = computeLagRows(connectionId, groupId);
        if (recordHistory) {
            persistHistory(connectionId, groupId, rows);
        }
        return rows;
    }

    public void collectHistory(long connectionId, String groupId) {
        List<KafkaPartitionLagDto> rows = computeLagRows(connectionId, groupId);
        persistHistory(connectionId, groupId, rows);
    }

    private List<KafkaPartitionLagDto> computeLagRows(long connectionId, String groupId) {
        AdminClient admin = admin(connectionId);
        long warn = systemSettingsService.getKafkaLagWarningThreshold();
        long crit = systemSettingsService.getKafkaLagCriticalThreshold();
        try {
            ListConsumerGroupOffsetsResult offRes = admin.listConsumerGroupOffsets(groupId);
            Map<TopicPartition, OffsetAndMetadata> committed = offRes.partitionsToOffsetAndMetadata()
                .get(ADMIN_TIMEOUT_SEC, TimeUnit.SECONDS);
            if (committed == null || committed.isEmpty()) {
                return Collections.emptyList();
            }
            Map<TopicPartition, OffsetSpec> latestSpecs = new HashMap<>();
            for (TopicPartition tp : committed.keySet()) {
                latestSpecs.put(tp, OffsetSpec.latest());
            }
            Map<TopicPartition, ListOffsetsResult.ListOffsetsResultInfo> latest = admin.listOffsets(latestSpecs)
                .all()
                .get(ADMIN_TIMEOUT_SEC, TimeUnit.SECONDS);

            List<KafkaPartitionLagDto> rows = new ArrayList<>();
            for (Map.Entry<TopicPartition, OffsetAndMetadata> e : committed.entrySet()) {
                TopicPartition tp = e.getKey();
                long current = e.getValue() != null ? e.getValue().offset() : 0L;
                ListOffsetsResult.ListOffsetsResultInfo endInfo = latest.get(tp);
                long end = endInfo != null ? endInfo.offset() : current;
                long lag = Math.max(0, end - current);
                KafkaPartitionLagDto row = new KafkaPartitionLagDto();
                row.setTopic(tp.topic());
                row.setPartition(tp.partition());
                row.setCurrentOffset(current);
                row.setEndOffset(end);
                row.setLag(lag);
                row.setLagStatus(lagStatus(lag, warn, crit));
                rows.add(row);
            }
            rows.sort((a, b) -> {
                int c = a.getTopic().compareTo(b.getTopic());
                if (c != 0) {
                    return c;
                }
                return Integer.compare(a.getPartition(), b.getPartition());
            });
            return rows;
        } catch (ExecutionException e) {
            Throwable c = e.getCause();
            if (c != null && c.getMessage() != null && c.getMessage().contains("GroupId")) {
                throw AiServiceException.notFound("消费组不存在");
            }
            throw new AiServiceException(400, "Kafka 操作失败: " + e.getMessage());
        } catch (Exception e) {
            log.error("getConsumerGroupOffsets failed", e);
            throw new AiServiceException(400, "无法连接到 Kafka 集群: " + e.getMessage());
        }
    }

    private static String lagStatus(long lag, long warn, long crit) {
        if (lag <= warn) {
            return "NORMAL";
        }
        if (lag <= crit) {
            return "WARNING";
        }
        return "CRITICAL";
    }

    private void persistHistory(long connectionId, String groupId, List<KafkaPartitionLagDto> rows) {
        for (KafkaPartitionLagDto r : rows) {
            KafkaConsumeHistory h = new KafkaConsumeHistory();
            h.setConnectionId(connectionId);
            h.setConsumerGroupId(groupId);
            h.setTopic(r.getTopic());
            h.setPartitionNum(r.getPartition());
            h.setConsumedMessages(0);
            h.setCurrentOffset(r.getCurrentOffset());
            h.setEndOffset(r.getEndOffset());
            h.setLag(r.getLag());
            consumeHistoryRepository.save(h);
        }
    }

    public List<KafkaConsumerMemberDto> getConsumerGroupMembers(long connectionId, String groupId) {
        AdminClient admin = admin(connectionId);
        try {
            Map<String, ConsumerGroupDescription> map = admin.describeConsumerGroups(Collections.singleton(groupId))
                .all()
                .get(ADMIN_TIMEOUT_SEC, TimeUnit.SECONDS);
            ConsumerGroupDescription d = map.get(groupId);
            if (d == null) {
                throw AiServiceException.notFound("消费组不存在");
            }
            List<KafkaConsumerMemberDto> list = new ArrayList<>();
            if (d.members() == null) {
                return list;
            }
            for (MemberDescription md : d.members()) {
                KafkaConsumerMemberDto m = new KafkaConsumerMemberDto();
                m.setMemberId(md.consumerId());
                m.setClientId(md.clientId());
                m.setHost(md.host());
                List<String> assigns = new ArrayList<>();
                if (md.assignment() != null && md.assignment().topicPartitions() != null) {
                    for (TopicPartition tp : md.assignment().topicPartitions()) {
                        assigns.add(tp.topic() + "-" + tp.partition());
                    }
                }
                m.setAssignments(assigns);
                list.add(m);
            }
            return list;
        } catch (Exception e) {
            log.error("getConsumerGroupMembers failed", e);
            throw new AiServiceException(400, "Kafka 操作失败: " + e.getMessage());
        }
    }

    public Page<KafkaConsumeHistory> listHistory(long connectionId, String groupId, LocalDateTime from, LocalDateTime to, int page, int size) {
        Pageable pg = PageRequest.of(Math.max(0, page - 1), Math.max(1, Math.min(size, 200)));
        if (groupId == null || groupId.isBlank()) {
            return consumeHistoryRepository.findByConnectionIdAndRecordedAtBetweenOrderByRecordedAtDesc(connectionId, from, to, pg);
        }
        return consumeHistoryRepository.findByConnectionIdAndConsumerGroupIdAndRecordedAtBetweenOrderByRecordedAtDesc(
            connectionId, groupId, from, to, pg);
    }

    public List<KafkaHistorySummaryBucketDto> historySummary(long connectionId, String groupId, LocalDateTime from, LocalDateTime to, String granularity) {
        // @AI-Begin Kc4Nv 20260918 Claude
        // 移除 Timestamp 包装：4 条聚合查询已改为跨库 JPQL，时间参数统一用 LocalDateTime
        // @AI-End Kc4Nv 20260918 Claude
        boolean day = "day".equalsIgnoreCase(granularity);
        List<Object[]> raw;
        // @AI-Begin Kc8Rm 20260918 Claude
        if (groupId == null || groupId.isBlank()) {
            raw = day ? consumeHistoryRepository.summarizeByDay(connectionId, from, to)
                : consumeHistoryRepository.summarizeByHour(connectionId, from, to);
        } else {
            raw = day ? consumeHistoryRepository.summarizeByDayForGroup(connectionId, groupId, from, to)
                : consumeHistoryRepository.summarizeByHourForGroup(connectionId, groupId, from, to);
        }
        // @AI-End Kc8Rm 20260918 Claude
        List<KafkaHistorySummaryBucketDto> out = new ArrayList<>();
        for (Object[] row : raw) {
            KafkaHistorySummaryBucketDto b = new KafkaHistorySummaryBucketDto();
            b.setTimeBucket(String.valueOf(row[0]));
            b.setAvgLag(row[1] != null ? ((Number) row[1]).doubleValue() : 0);
            b.setTotalConsumed(row[2] != null ? ((Number) row[2]).longValue() : 0L);
            b.setSampleCount(row[3] != null ? ((Number) row[3]).longValue() : 0L);
            out.add(b);
        }
        return out;
    }

    private AdminClient admin(long connectionId) {
        ConnectionDTO dto = requireKafkaDto(connectionId);
        return kafkaConnectionManager.getAdminClient(dto, connectionId, 0);
    }

    private ConnectionDTO requireKafkaDto(long connectionId) {
        ConnectionConfig config = connectionConfigRepository.findById(connectionId)
            .orElseThrow(() -> AiServiceException.notFound("连接配置不存在"));
        if (!DatabaseType.KAFKA.getCode().equalsIgnoreCase(config.getDatabaseType())) {
            throw new AiServiceException(400, "连接类型不是 Kafka");
        }
        return connectionService.convertEntityToDto(config);
    }
}
// @AI-End u3V8w 20260512 @@Qoder
