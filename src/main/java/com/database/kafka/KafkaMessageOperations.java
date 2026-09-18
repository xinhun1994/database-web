package com.database.kafka;

import com.database.dto.ConnectionDTO;
import com.database.dto.kafka.*;
import com.database.enums.DatabaseType;
import com.database.exception.AiServiceException;
import com.database.model.ConnectionConfig;
import com.database.model.KafkaMessageAudit;
import com.database.repository.ConnectionConfigRepository;
import com.database.repository.KafkaMessageAuditRepository;
import com.database.service.ConnectionService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.DeletedRecords;
import org.apache.kafka.clients.admin.RecordsToDelete;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.OffsetAndTimestamp;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.springframework.beans.factory.annotation.Value;
// @AI-Begin j8W3e 20260909 Claude
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
// @AI-End j8W3e 20260909 Claude
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
// @AI-Begin h2K6p 20260909 Claude
import java.time.LocalDateTime;
// @AI-End h2K6p 20260909 Claude
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
// @AI-Begin v2Q6r 20260909 Claude
import java.util.HashSet;
import java.util.Set;
// @AI-End v2Q6r 20260909 Claude
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Kafka 消息搜索、生产、删除审计、重发。
 */
@Component
@RequiredArgsConstructor
@Slf4j
// @AI-Begin t9R4s 20260512 @@Qoder
public class KafkaMessageOperations {

    private static final int ADMIN_TIMEOUT_SEC = 45;
    private static final int MAX_EMPTY_POLLS = 80;

    private final ConnectionConfigRepository connectionConfigRepository;
    private final ConnectionService connectionService;
    private final KafkaConnectionManager kafkaConnectionManager;
    private final KafkaMessageAuditRepository kafkaMessageAuditRepository;
    private final KafkaSearchTaskHolder kafkaSearchTaskHolder;
    private final KafkaAsyncSearchRunner kafkaAsyncSearchRunner;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${kafka.search.max-sync-offset-span:10000}")
    private long maxSyncOffsetSpan;
    @Value("${kafka.search.max-sync-time-span-hours:24}")
    private int maxSyncTimeSpanHours;
    @Value("${kafka.search.default-page-size:20}")
    private int defaultPageSize;
    @Value("${kafka.search.max-page-size:200}")
    private int maxPageSize;
    @Value("${kafka.connection.consumer-timeout-ms:30000}")
    private long consumerOperationTimeoutMs;

    public boolean shouldUseAsyncSearch(KafkaMessageSearchParams p) {
        Long of = p.getOffsetFrom();
        Long ot = p.getOffsetTo();
        if (of != null && ot != null && ot >= of && (ot - of) > maxSyncOffsetSpan) {
            return true;
        }
        Long st = p.getStartTime();
        Long et = p.getEndTime();
        if (st != null && et != null && et > st) {
            long span = et - st;
            return span > (long) maxSyncTimeSpanHours * 3600_000L;
        }
        return false;
    }

    public KafkaAsyncSearchAcceptedDto startAsyncSearch(KafkaMessageSearchParams p) {
        String taskId = UUID.randomUUID().toString();
        kafkaSearchTaskHolder.begin(taskId);
        kafkaAsyncSearchRunner.runSearch(taskId, p);
        return new KafkaAsyncSearchAcceptedDto(taskId, estimateRecords(p));
    }

    public KafkaAsyncSearchStatusDto getSearchTaskStatus(String taskId) {
        KafkaAsyncSearchStatusDto s = kafkaSearchTaskHolder.getStatus(taskId);
        if (s == null) {
            throw AiServiceException.notFound("查询任务不存在或已过期");
        }
        return s;
    }

    private long estimateRecords(KafkaMessageSearchParams p) {
        Long of = p.getOffsetFrom();
        Long ot = p.getOffsetTo();
        if (of != null && ot != null && ot >= of) {
            return Math.min(500_000L, ot - of + 1);
        }
        Long st = p.getStartTime();
        Long et = p.getEndTime();
        if (st != null && et != null && et > st) {
            return Math.min(500_000L, (et - st) / 10);
        }
        return 10_000L;
    }

    // @AI-Begin w3L8n 20260512 @@Qoder
    public KafkaMessageSearchPageDto executeSearch(KafkaMessageSearchParams p) {
        ConnectionDTO dto = requireKafkaDto(p.getConnectionId());
        int page = Math.max(1, p.getPage() <= 0 ? 1 : p.getPage());
        int size = p.getSize() <= 0 ? defaultPageSize : Math.min(p.getSize(), maxPageSize);
        long skip = (long) (page - 1) * size;
        if (skip > 1_000_000L) {
            throw new AiServiceException(400, "页码过大，请缩小范围或使用更精确的筛选条件");
        }

        String groupId = "database-web-search-" + p.getConnectionId() + "-" + UUID.randomUUID();
        int saslIdx = p.getSaslUserIndex();
        long deadline = System.currentTimeMillis() + consumerOperationTimeoutMs;

        Long st = p.getStartTime();
        Long et = p.getEndTime();
        Long ofrom = p.getOffsetFrom();
        Long oto = p.getOffsetTo();
        if (st == null && et == null && ofrom == null && oto == null) {
            et = System.currentTimeMillis();
            st = et - 24L * 3600_000L;
        }

        List<KafkaMessageRecordDto> pageRecords = new ArrayList<>();
        long matched = 0;
        boolean hasMore = false;

        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(
                KafkaClientPropertiesFactory.buildConsumerProperties(dto, saslIdx, groupId))) {

            List<TopicPartition> tps = resolveTopicPartitions(consumer, p.getTopic(), p.getPartition());
            tps.sort(java.util.Comparator.comparingInt(TopicPartition::partition));
            Map<TopicPartition, Long> beginning = consumer.beginningOffsets(tps);
            Map<TopicPartition, Long> endOffsets = consumer.endOffsets(tps);

            outer:
            for (int i = 0; i < tps.size(); i++) {
                TopicPartition tp = tps.get(i);
                if (System.currentTimeMillis() >= deadline) {
                    throw new AiServiceException(408, "消息查询超时，请缩小查询范围");
                }

                consumer.assign(Collections.singletonList(tp));
                seekPartitionStart(consumer, tp, st, ofrom, beginning);

                long endExclusive = endExclusiveFor(tp, endOffsets, oto);
                int emptyStreak = 0;
                while (consumer.position(tp) < endExclusive) {
                    if (System.currentTimeMillis() >= deadline) {
                        throw new AiServiceException(408, "消息查询超时，请缩小查询范围");
                    }
                    ConsumerRecords<String, String> records = consumer.poll(Duration.ofMillis(500));
                    if (records.isEmpty()) {
                        emptyStreak++;
                        if (emptyStreak >= MAX_EMPTY_POLLS && consumer.position(tp) >= endExclusive) {
                            break;
                        }
                        continue;
                    }
                    emptyStreak = 0;
                    for (ConsumerRecord<String, String> r : records.records(tp)) {
                        if (r.offset() >= endExclusive) {
                            break;
                        }
                        if (!matchesRecordFilters(p, r, st, et, ofrom, oto)) {
                            continue;
                        }
                        if (matched < skip) {
                            matched++;
                            continue;
                        }
                        if (pageRecords.size() < size) {
                            pageRecords.add(toRecordDto(r));
                            matched++;
                        } else {
                            hasMore = true;
                            break outer;
                        }
                    }
                }

                if (pageRecords.size() >= size) {
                    if (i < tps.size() - 1
                        && hasFurtherMatchInLaterPartitions(
                            consumer, tps, i + 1, p, st, et, ofrom, oto, beginning, endOffsets, deadline)) {
                        hasMore = true;
                    }
                    break;
                }
            }
        }

        long total = hasMore ? (skip + pageRecords.size() + 1) : matched;
        KafkaMessageSearchPageDto out = new KafkaMessageSearchPageDto();
        out.setRecords(pageRecords);
        out.setTotal(total);
        out.setCurrent(page);
        out.setSize(size);
        out.setHasMore(hasMore);
        return out;
    }

    private static void seekPartitionStart(
            KafkaConsumer<String, String> consumer,
            TopicPartition tp,
            Long st,
            Long ofrom,
            Map<TopicPartition, Long> beginning) {
        if (st != null) {
            Map<TopicPartition, Long> tsMap = Collections.singletonMap(tp, st);
            Map<TopicPartition, OffsetAndTimestamp> offs = consumer.offsetsForTimes(tsMap);
            OffsetAndTimestamp oat = offs.get(tp);
            long seekPos = oat != null ? oat.offset() : beginning.getOrDefault(tp, 0L);
            consumer.seek(tp, seekPos);
        } else {
            long beg = beginning.getOrDefault(tp, 0L);
            long start = ofrom != null ? Math.max(ofrom, beg) : beg;
            consumer.seek(tp, start);
        }
    }

    private static boolean matchesRecordFilters(
            KafkaMessageSearchParams p,
            ConsumerRecord<String, String> r,
            Long st,
            Long et,
            Long ofrom,
            Long oto) {
        if (oto != null && r.offset() > oto) {
            return false;
        }
        if (ofrom != null && r.offset() < ofrom) {
            return false;
        }
        if (st != null && r.timestamp() < st) {
            return false;
        }
        if (et != null && r.timestamp() > et) {
            return false;
        }
        if (p.getKey() != null && !p.getKey().isEmpty()) {
            if (r.key() == null || !p.getKey().equals(r.key())) {
                return false;
            }
        }
        if (p.getValue() != null && !p.getValue().isEmpty()) {
            if (r.value() == null || !r.value().contains(p.getValue())) {
                return false;
            }
        }
        return true;
    }

    private static long endExclusiveFor(TopicPartition tp, Map<TopicPartition, Long> endOffsets, Long oto) {
        long endExclusive = endOffsets.getOrDefault(tp, Long.MAX_VALUE);
        if (oto != null) {
            endExclusive = Math.min(endExclusive, oto + 1);
        }
        return endExclusive;
    }

    private static boolean hasFurtherMatchInLaterPartitions(
            KafkaConsumer<String, String> consumer,
            List<TopicPartition> tps,
            int fromIndex,
            KafkaMessageSearchParams p,
            Long st,
            Long et,
            Long ofrom,
            Long oto,
            Map<TopicPartition, Long> beginning,
            Map<TopicPartition, Long> endOffsets,
            long deadline) {
        int maxPollsTotal = 48;
        int pollsDone = 0;
        for (int idx = fromIndex; idx < tps.size() && pollsDone < maxPollsTotal; idx++) {
            TopicPartition tp = tps.get(idx);
            if (System.currentTimeMillis() >= deadline) {
                return false;
            }
            consumer.assign(Collections.singletonList(tp));
            seekPartitionStart(consumer, tp, st, ofrom, beginning);
            long endExclusive = endExclusiveFor(tp, endOffsets, oto);
            int emptyStreak = 0;
            while (consumer.position(tp) < endExclusive && pollsDone < maxPollsTotal) {
                if (System.currentTimeMillis() >= deadline) {
                    return false;
                }
                ConsumerRecords<String, String> records = consumer.poll(Duration.ofMillis(400));
                pollsDone++;
                if (records.isEmpty()) {
                    emptyStreak++;
                    if (emptyStreak >= 8 && consumer.position(tp) >= endExclusive) {
                        break;
                    }
                    continue;
                }
                emptyStreak = 0;
                for (ConsumerRecord<String, String> r : records.records(tp)) {
                    if (r.offset() >= endExclusive) {
                        break;
                    }
                    if (matchesRecordFilters(p, r, st, et, ofrom, oto)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
    // @AI-End w3L8n 20260512 @@Qoder

    private List<TopicPartition> resolveTopicPartitions(KafkaConsumer<String, String> consumer, String topic, Integer partition) {
        List<org.apache.kafka.common.PartitionInfo> infos = consumer.partitionsFor(topic);
        if (infos == null || infos.isEmpty()) {
            throw AiServiceException.notFound("Topic " + topic + " 不存在");
        }
        List<TopicPartition> tps = new ArrayList<>();
        for (org.apache.kafka.common.PartitionInfo pi : infos) {
            if (partition != null && pi.partition() != partition) {
                continue;
            }
            tps.add(new TopicPartition(topic, pi.partition()));
        }
        if (tps.isEmpty()) {
            throw new AiServiceException(400, "分区不存在");
        }
        return tps;
    }

    private KafkaMessageRecordDto toRecordDto(ConsumerRecord<String, String> r) {
        KafkaMessageRecordDto d = new KafkaMessageRecordDto();
        d.setPartition(r.partition());
        d.setOffset(r.offset());
        d.setTimestamp(r.timestamp());
        d.setTimestampType(r.timestampType() != null ? r.timestampType().name() : null);
        d.setKey(r.key());
        d.setValue(r.value());
        Map<String, String> headers = new LinkedHashMap<>();
        for (Header h : r.headers()) {
            if (h.value() != null) {
                headers.put(h.key(), new String(h.value(), StandardCharsets.UTF_8));
            } else {
                headers.put(h.key(), "");
            }
        }
        d.setHeaders(headers);
        int sz = (r.key() != null ? r.key().getBytes(StandardCharsets.UTF_8).length : 0)
            + (r.value() != null ? r.value().getBytes(StandardCharsets.UTF_8).length : 0);
        d.setSize(sz);
        return d;
    }

    public KafkaProduceBatchResponseDto produceBatch(long connectionId, String topic, KafkaProduceBatchRequest request) {
        ConnectionDTO dto = requireKafkaDto(connectionId);
        int saslIdx = request.getSaslUserIndex() != null ? request.getSaslUserIndex() : 0;
        KafkaProducer<String, String> producer = kafkaConnectionManager.getProducer(dto, connectionId, saslIdx);
        List<KafkaProduceResultItemDto> results = new ArrayList<>();
        int ok = 0;
        if (request.getMessages() == null) {
            throw AiServiceException.badRequest("messages 不能为空");
        }
        for (KafkaProduceMessageItemDto m : request.getMessages()) {
            KafkaProduceResultItemDto one = new KafkaProduceResultItemDto();
            try {
                ProducerRecord<String, String> rec = new ProducerRecord<>(
                    topic,
                    m.getPartition() != null ? m.getPartition() : null,
                    m.getKey(),
                    m.getValue());
                RecordMetadata meta = producer.send(rec).get(30, TimeUnit.SECONDS);
                one.setPartition(meta.partition());
                one.setOffset(meta.offset());
                one.setStatus("SUCCESS");
                ok++;
            } catch (Exception e) {
                one.setPartition(m.getPartition() != null ? m.getPartition() : -1);
                one.setOffset(-1L);
                one.setStatus("FAILED");
                one.setErrorMessage(e.getMessage());
            }
            results.add(one);
        }
        KafkaProduceBatchResponseDto resp = new KafkaProduceBatchResponseDto();
        resp.setSent(ok);
        resp.setResults(results);
        return resp;
    }

    // @AI-Begin q3N8v 20260909 Claude
    public KafkaDeleteMessagesResultDto deleteMessages(long connectionId, String topic, KafkaDeleteMessagesRequest request) {
        List<KafkaPartitionDeleteSpecDto> specs = request.getPartitions();
        String reason = request.getReason();
        validateDeleteSpecs(specs, reason);
        ConnectionDTO dto = requireKafkaDto(connectionId);
        int saslIdx = request.getSaslUserIndex() != null ? request.getSaslUserIndex() : 0;
        AdminClient admin = kafkaConnectionManager.getAdminClient(dto, connectionId, saslIdx);
        String user = currentUsername();

        Map<TopicPartition, RecordsToDelete> toDelete = new LinkedHashMap<>();
        for (KafkaPartitionDeleteSpecDto spec : specs) {
            toDelete.put(new TopicPartition(topic, spec.getPartition()),
                RecordsToDelete.beforeOffset(spec.getBeforeOffset()));
        }

        Map<TopicPartition, KafkaFuture<DeletedRecords>> futures;
        try {
            futures = admin.deleteRecords(toDelete).lowWatermarks();
        } catch (Exception e) {
            log.error("删除消息请求提交失败, connectionId={}, topic={}", connectionId, topic, e);
            throw new AiServiceException(400, "删除消息失败: " + e.getMessage());
        }

        List<KafkaPartitionDeleteResultDto> results = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        List<Integer> succeededPartitions = new ArrayList<>();
        for (KafkaPartitionDeleteSpecDto spec : specs) {
            TopicPartition tp = new TopicPartition(topic, spec.getPartition());
            KafkaPartitionDeleteResultDto item = new KafkaPartitionDeleteResultDto();
            item.setPartition(spec.getPartition());
            item.setRequestedBeforeOffset(spec.getBeforeOffset());
            try {
                // 逐分区独立等待：单个分区失败不影响其他分区生效，且成功分区立即落审计
                DeletedRecords deleted = futures.get(tp).get(ADMIN_TIMEOUT_SEC, TimeUnit.SECONDS);
                item.setLowWatermark(deleted.lowWatermark());
                item.setSuccess(true);
                succeededPartitions.add(spec.getPartition());
                saveDeleteAuditQuietly(connectionId, topic, spec, user, reason);
            } catch (Exception e) {
                item.setSuccess(false);
                item.setErrorMessage(e.getMessage());
                failures.add("分区" + spec.getPartition() + "(" + e.getMessage() + ")");
                log.warn("分区 {} 删除消息失败, topic={}", spec.getPartition(), topic, e);
            }
            results.add(item);
        }

        KafkaDeleteMessagesResultDto out = new KafkaDeleteMessagesResultDto();
        out.setResults(results);
        out.setSuccessCount(succeededPartitions.size());
        out.setFailureCount(failures.size());
        if (!failures.isEmpty()) {
            log.warn("部分分区删除失败, connectionId={}, topic={}, 成功分区={}, 失败={}",
                connectionId, topic, succeededPartitions, failures);
            throw new AiServiceException(400, "部分分区删除失败: " + String.join("、", failures)
                + "；成功分区 " + succeededPartitions + " 已生效并记录审计");
        }
        return out;
    }

    private void validateDeleteSpecs(List<KafkaPartitionDeleteSpecDto> specs, String reason) {
        if (specs == null || specs.isEmpty()) {
            throw AiServiceException.badRequest("partitions 不能为空");
        }
        if (reason == null || reason.isBlank()) {
            throw AiServiceException.badRequest("删除原因必填");
        }
        Set<Integer> seen = new HashSet<>();
        for (KafkaPartitionDeleteSpecDto spec : specs) {
            if (spec.getBeforeOffset() <= 0) {
                throw AiServiceException.badRequest("beforeOffset 必须大于 0");
            }
            if (!seen.add(spec.getPartition())) {
                throw AiServiceException.badRequest("分区重复: " + spec.getPartition());
            }
        }
    }

    private void saveDeleteAuditQuietly(long connectionId, String topic,
                                        KafkaPartitionDeleteSpecDto spec, String user, String reason) {
        try {
            kafkaMessageAuditRepository.save(buildDeleteAudit(connectionId, topic, spec, user, reason));
        } catch (Exception e) {
            // broker 端删除已生效，审计落库失败仅记录日志，不能伪装成删除失败
            log.error("删除审计写入失败但 broker 删除已生效, connectionId={}, topic={}, partition={}",
                connectionId, topic, spec.getPartition(), e);
        }
    }

    private KafkaMessageAudit buildDeleteAudit(long connectionId, String topic,
                                               KafkaPartitionDeleteSpecDto spec, String user, String reason) {
        KafkaMessageAudit audit = new KafkaMessageAudit();
        audit.setConnectionId(connectionId);
        audit.setTopic(topic);
        audit.setPartitionNum(spec.getPartition());
        audit.setOffset(spec.getBeforeOffset() - 1);
        audit.setMessageKey(null);
        try {
            audit.setMessageValue(objectMapper.writeValueAsString(Map.of(
                "type", "prefix-delete",
                "beforeOffset", spec.getBeforeOffset())));
        } catch (JsonProcessingException e) {
            audit.setMessageValue("{\"type\":\"prefix-delete\"}");
        }
        audit.setHeaders(null);
        audit.setDeletedBy(user);
        audit.setReason(reason);
        return audit;
    }

    public Page<KafkaMessageAuditDto> listDeleteAudits(long connectionId, String topic,
                                                       LocalDateTime from, LocalDateTime to,
                                                       int page, int size) {
        requireKafkaDto(connectionId);
        Pageable pg = PageRequest.of(Math.max(0, page - 1), Math.max(1, Math.min(size, 200)));
        Page<KafkaMessageAudit> audits;
        if (topic == null || topic.isBlank()) {
            audits = kafkaMessageAuditRepository
                .findByConnectionIdAndDeletedAtBetweenOrderByDeletedAtDesc(connectionId, from, to, pg);
        } else {
            audits = kafkaMessageAuditRepository
                .findByConnectionIdAndTopicAndDeletedAtBetweenOrderByDeletedAtDesc(
                    connectionId, topic, from, to, pg);
        }
        return audits.map(this::toAuditDto);
    }

    private KafkaMessageAuditDto toAuditDto(KafkaMessageAudit a) {
        KafkaMessageAuditDto d = new KafkaMessageAuditDto();
        d.setId(a.getId());
        d.setTopic(a.getTopic());
        d.setPartitionNum(a.getPartitionNum());
        d.setOffset(a.getOffset());
        d.setBeforeOffset(a.getOffset() == null ? null : a.getOffset() + 1);
        d.setDeletedBy(a.getDeletedBy());
        d.setReason(a.getReason());
        d.setDeletedAt(a.getDeletedAt());
        return d;
    }
    // @AI-End q3N8v 20260909 Claude

    private String currentUsername() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a != null ? a.getName() : "system";
    }

    public void resendBatch(long connectionId, KafkaResendBatchRequest request) {
        if (request.getMessages() == null || request.getMessages().isEmpty()) {
            throw AiServiceException.badRequest("messages 不能为空");
        }
        ConnectionDTO dto = requireKafkaDto(connectionId);
        int saslIdx = request.getSaslUserIndex() != null ? request.getSaslUserIndex() : 0;
        KafkaProducer<String, String> producer = kafkaConnectionManager.getProducer(dto, connectionId, saslIdx);
        String groupId = "database-web-resend-" + connectionId + "-" + UUID.randomUUID();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(
            KafkaClientPropertiesFactory.buildConsumerProperties(dto, saslIdx, groupId))) {
            for (KafkaResendItemDto item : request.getMessages()) {
                ConsumerRecord<String, String> found = readOneRecord(consumer, item.getTopic(), item.getPartition(), item.getOffset());
                ProducerRecord<String, String> pr = new ProducerRecord<>(
                    item.getTopic(),
                    item.getPartition(),
                    found.key(),
                    found.value());
                pr.headers().add("x-resend-source", "database-web".getBytes(StandardCharsets.UTF_8));
                pr.headers().add("x-resend-time", Instant.now().toString().getBytes(StandardCharsets.UTF_8));
                pr.headers().add("x-original-offset", String.valueOf(item.getOffset()).getBytes(StandardCharsets.UTF_8));
                for (Header h : found.headers()) {
                    if (!h.key().startsWith("x-resend-") && !h.key().equals("x-original-offset")) {
                        pr.headers().add(h);
                    }
                }
                try {
                    producer.send(pr).get(30, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new AiServiceException(400, "重发失败: " + e.getMessage());
                }
            }
        }
    }

    private ConsumerRecord<String, String> readOneRecord(KafkaConsumer<String, String> consumer,
                                                         String topic, int partition, long offset) {
        TopicPartition tp = new TopicPartition(topic, partition);
        consumer.assign(Collections.singletonList(tp));
        consumer.seek(tp, offset);
        int tries = 0;
        while (tries++ < 100) {
            ConsumerRecords<String, String> recs = consumer.poll(java.time.Duration.ofMillis(300));
            for (ConsumerRecord<String, String> r : recs.records(tp)) {
                if (r.offset() == offset) {
                    return r;
                }
            }
        }
        throw AiServiceException.notFound("消息不存在 offset=" + offset);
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
// @AI-End t9R4s 20260512 @@Qoder
