package com.database.service.impl;

import com.database.dto.ConnectionDTO;
import com.database.dto.kafka.KafkaTopicInfoDto;
import com.database.dto.kafka.KafkaTopicRequest;
import com.database.enums.DatabaseType;
import com.database.exception.AiServiceException;
import com.database.kafka.KafkaConnectionManager;
import com.database.kafka.KafkaConsumerGroupOperations;
import com.database.kafka.KafkaMessageOperations;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.ConnectionService;
import com.database.service.KafkaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AlterConfigOp;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.clients.admin.DescribeConfigsResult;
import org.apache.kafka.clients.admin.DescribeTopicsResult;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.config.TopicConfig;
import org.apache.kafka.common.errors.TopicExistsException;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class KafkaServiceImpl implements KafkaService {

    private final ConnectionConfigRepository connectionConfigRepository;
    private final ConnectionService connectionService;
    private final KafkaConnectionManager kafkaConnectionManager;
    private final KafkaMessageOperations kafkaMessageOperations;
    private final KafkaConsumerGroupOperations kafkaConsumerGroupOperations;

    // @AI-Begin w2x5y 20260512 @@Qoder
    private static final int ADMIN_TIMEOUT_SEC = 45;

    private ConnectionDTO requireKafkaDto(long connectionId) {
        ConnectionConfig config = connectionConfigRepository.findById(connectionId)
            .orElseThrow(() -> AiServiceException.notFound("连接配置不存在"));
        if (!DatabaseType.KAFKA.getCode().equalsIgnoreCase(config.getDatabaseType())) {
            throw new AiServiceException(400, "连接类型不是 Kafka");
        }
        return connectionService.convertEntityToDto(config);
    }

    private AdminClient adminClient(long connectionId) {
        ConnectionDTO dto = requireKafkaDto(connectionId);
        return kafkaConnectionManager.getAdminClient(dto, connectionId, 0);
    }

    @Override
    public List<KafkaTopicInfoDto> listTopics(long connectionId) {
        try {
            AdminClient client = adminClient(connectionId);
            Set<String> names = client.listTopics().names().get(ADMIN_TIMEOUT_SEC, TimeUnit.SECONDS);
            if (names == null || names.isEmpty()) {
                return Collections.emptyList();
            }
            DescribeTopicsResult tr = client.describeTopics(names);
            Map<String, TopicDescription> descMap = tr.all().get(ADMIN_TIMEOUT_SEC, TimeUnit.SECONDS);

            Collection<ConfigResource> cfgResources = names.stream()
                .map(n -> new ConfigResource(ConfigResource.Type.TOPIC, n))
                .collect(Collectors.toList());
            Map<ConfigResource, Config> cfgResult = client.describeConfigs(cfgResources)
                .all()
                .get(ADMIN_TIMEOUT_SEC, TimeUnit.SECONDS);

            List<KafkaTopicInfoDto> list = new ArrayList<>();
            for (String name : names.stream().sorted().collect(Collectors.toList())) {
                TopicDescription td = descMap.get(name);
                if (td == null) {
                    continue;
                }
                list.add(toDto(td, cfgResult.get(new ConfigResource(ConfigResource.Type.TOPIC, name))));
            }
            return list;
        } catch (ExecutionException e) {
            unwrapAndRethrow(e);
            throw new AiServiceException(400, "Kafka 操作失败: " + e.getMessage());
        } catch (AiServiceException e) {
            throw e;
        } catch (Exception e) {
            log.error("listTopics failed", e);
            throw new AiServiceException(400, "无法连接到 Kafka 集群: " + e.getMessage());
        }
    }

    @Override
    public KafkaTopicInfoDto getTopic(long connectionId, String topicName) {
        try {
            AdminClient client = adminClient(connectionId);
            DescribeTopicsResult tr = client.describeTopics(Collections.singleton(topicName));
            Map<String, TopicDescription> descMap = tr.all().get(ADMIN_TIMEOUT_SEC, TimeUnit.SECONDS);
            TopicDescription td = descMap.get(topicName);
            if (td == null) {
                throw AiServiceException.notFound("Topic " + topicName + " 不存在");
            }
            ConfigResource resource = new ConfigResource(ConfigResource.Type.TOPIC, topicName);
            DescribeConfigsResult cr = client.describeConfigs(Collections.singleton(resource));
            Config cfg = cr.all().get(ADMIN_TIMEOUT_SEC, TimeUnit.SECONDS).get(resource);
            return toDto(td, cfg);
        } catch (ExecutionException e) {
            Throwable c = e.getCause();
            if (c instanceof UnknownTopicOrPartitionException) {
                throw AiServiceException.notFound("Topic " + topicName + " 不存在");
            }
            unwrapAndRethrow(e);
            throw new AiServiceException(400, "Kafka 操作失败: " + e.getMessage());
        } catch (AiServiceException e) {
            throw e;
        } catch (Exception e) {
            log.error("getTopic failed", e);
            throw new AiServiceException(400, "无法连接到 Kafka 集群: " + e.getMessage());
        }
    }

    @Override
    public void createTopic(long connectionId, KafkaTopicRequest request) {
        if (request.getTopicName() == null || request.getTopicName().trim().isEmpty()) {
            throw new AiServiceException(400, "Topic 名称不能为空");
        }
        String name = request.getTopicName().trim();
        int partitions = request.getPartitions() != null ? request.getPartitions() : 6;
        short rf = request.getReplicationFactor() != null ? request.getReplicationFactor() : 1;
        Map<String, String> configs = topicConfigsFromRequest(request);
        NewTopic newTopic = new NewTopic(name, partitions, rf).configs(configs);
        try {
            adminClient(connectionId).createTopics(Collections.singleton(newTopic)).all().get(ADMIN_TIMEOUT_SEC, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof TopicExistsException) {
                throw new AiServiceException(409, "Topic " + name + " 已存在");
            }
            unwrapAndRethrow(e);
            throw new AiServiceException(400, "创建 Topic 失败: " + e.getMessage());
        } catch (Exception e) {
            log.error("createTopic failed", e);
            throw new AiServiceException(400, "创建 Topic 失败: " + e.getMessage());
        }
    }

    @Override
    public void updateTopic(long connectionId, String topicName, KafkaTopicRequest request) {
        if (request.getPartitions() != null) {
            KafkaTopicInfoDto current = getTopic(connectionId, topicName);
            if (request.getPartitions() != current.getPartitions()) {
                throw new AiServiceException(400, "不支持修改 Topic 分区数");
            }
        }
        Map<String, String> updates = topicConfigsFromRequest(request);
        if (updates.isEmpty()) {
            return;
        }
        ConfigResource resource = new ConfigResource(ConfigResource.Type.TOPIC, topicName);
        List<AlterConfigOp> ops = new ArrayList<>();
        for (Map.Entry<String, String> e : updates.entrySet()) {
            ops.add(new AlterConfigOp(new ConfigEntry(e.getKey(), e.getValue()), AlterConfigOp.OpType.SET));
        }
        try {
            adminClient(connectionId).incrementalAlterConfigs(Collections.singletonMap(resource, ops))
                .all()
                .get(ADMIN_TIMEOUT_SEC, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof UnknownTopicOrPartitionException) {
                throw AiServiceException.notFound("Topic " + topicName + " 不存在");
            }
            unwrapAndRethrow(e);
            throw new AiServiceException(400, "修改 Topic 失败: " + e.getMessage());
        } catch (AiServiceException e) {
            throw e;
        } catch (Exception e) {
            log.error("updateTopic failed", e);
            throw new AiServiceException(400, "修改 Topic 失败: " + e.getMessage());
        }
    }

    @Override
    public void deleteTopic(long connectionId, String topicName) {
        try {
            adminClient(connectionId).deleteTopics(Collections.singleton(topicName)).all().get(ADMIN_TIMEOUT_SEC, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof UnknownTopicOrPartitionException) {
                throw AiServiceException.notFound("Topic " + topicName + " 不存在");
            }
            unwrapAndRethrow(e);
            throw new AiServiceException(400, "删除 Topic 失败: " + e.getMessage());
        } catch (Exception e) {
            log.error("deleteTopic failed", e);
            throw new AiServiceException(400, "删除 Topic 失败: " + e.getMessage());
        }
    }

    private void unwrapAndRethrow(ExecutionException e) {
        Throwable c = e.getCause();
        if (c instanceof RuntimeException) {
            throw (RuntimeException) c;
        }
        if (c instanceof Error) {
            throw (Error) c;
        }
    }

    private Map<String, String> topicConfigsFromRequest(KafkaTopicRequest request) {
        Map<String, String> m = new LinkedHashMap<>();
        String policy = request.getCleanupPolicy() != null ? request.getCleanupPolicy() : "delete";
        m.put(TopicConfig.CLEANUP_POLICY_CONFIG, policy);
        long retention = request.getRetentionMs() != null ? request.getRetentionMs() : 604800000L;
        m.put(TopicConfig.RETENTION_MS_CONFIG, String.valueOf(retention));
        int maxBytes = request.getMaxMessageBytes() != null ? request.getMaxMessageBytes() : 1048576;
        m.put(TopicConfig.MAX_MESSAGE_BYTES_CONFIG, String.valueOf(maxBytes));
        String compression = request.getCompressionType() != null ? request.getCompressionType() : "none";
        m.put(TopicConfig.COMPRESSION_TYPE_CONFIG, compression);
        return m;
    }

    private KafkaTopicInfoDto toDto(TopicDescription td, Config topicConfig) {
        KafkaTopicInfoDto dto = new KafkaTopicInfoDto();
        dto.setName(td.name());
        dto.setPartitions(td.partitions().size());
        int rf = 0;
        Map<Integer, List<Integer>> replicas = new LinkedHashMap<>();
        for (org.apache.kafka.common.TopicPartitionInfo pi : td.partitions()) {
            List<Integer> ids = pi.replicas() == null ? Collections.emptyList()
                : pi.replicas().stream().map(Node::id).collect(Collectors.toList());
            replicas.put(pi.partition(), ids);
            if (rf == 0 && !ids.isEmpty()) {
                rf = ids.size();
            }
        }
        dto.setReplicationFactor(rf);
        dto.setPartitionReplicas(replicas);
        Map<String, String> cfgMap = new LinkedHashMap<>();
        if (topicConfig != null) {
            for (ConfigEntry ce : topicConfig.entries()) {
                cfgMap.put(ce.name(), ce.value());
            }
        }
        dto.setConfigs(cfgMap);
        dto.setConfigCount(cfgMap.size());
        dto.setSizeInBytes(0L);
        dto.setCreateTime(null);
        return dto;
    }
    // @AI-End w2x5y 20260512 @@Qoder

    // @AI-Begin x1Z4a 20260512 @@Qoder
    @Override
    public com.database.dto.kafka.KafkaMessageSearchPageDto searchMessagesSync(com.database.dto.kafka.KafkaMessageSearchParams params) {
        return kafkaMessageOperations.executeSearch(params);
    }

    @Override
    public boolean shouldAsyncSearch(com.database.dto.kafka.KafkaMessageSearchParams params) {
        return kafkaMessageOperations.shouldUseAsyncSearch(params);
    }

    @Override
    public com.database.dto.kafka.KafkaAsyncSearchAcceptedDto startAsyncMessageSearch(com.database.dto.kafka.KafkaMessageSearchParams params) {
        return kafkaMessageOperations.startAsyncSearch(params);
    }

    @Override
    public com.database.dto.kafka.KafkaAsyncSearchStatusDto getMessageSearchStatus(String taskId) {
        return kafkaMessageOperations.getSearchTaskStatus(taskId);
    }

    @Override
    public com.database.dto.kafka.KafkaProduceBatchResponseDto produceMessages(long connectionId, String topic, com.database.dto.kafka.KafkaProduceBatchRequest request) {
        return kafkaMessageOperations.produceBatch(connectionId, topic, request);
    }

    // @AI-Begin b6N2r 20260909 Claude
    @Override
    public com.database.dto.kafka.KafkaDeleteMessagesResultDto deleteMessages(long connectionId, String topic, com.database.dto.kafka.KafkaDeleteMessagesRequest request) {
        return kafkaMessageOperations.deleteMessages(connectionId, topic, request);
    }

    @Override
    public org.springframework.data.domain.Page<com.database.dto.kafka.KafkaMessageAuditDto> listDeleteAudits(
            long connectionId, String topic, java.time.LocalDateTime from, java.time.LocalDateTime to, int page, int size) {
        return kafkaMessageOperations.listDeleteAudits(connectionId, topic, from, to, page, size);
    }
    // @AI-End b6N2r 20260909 Claude

    @Override
    public void resendMessages(long connectionId, com.database.dto.kafka.KafkaResendBatchRequest request) {
        kafkaMessageOperations.resendBatch(connectionId, request);
    }

    @Override
    public java.util.List<com.database.dto.kafka.KafkaConsumerGroupSummaryDto> listConsumerGroups(long connectionId) {
        return kafkaConsumerGroupOperations.listConsumerGroups(connectionId);
    }

    @Override
    public java.util.List<com.database.dto.kafka.KafkaPartitionLagDto> getConsumerGroupOffsets(long connectionId, String groupId, boolean recordHistory) {
        return kafkaConsumerGroupOperations.getConsumerGroupOffsets(connectionId, groupId, recordHistory);
    }

    @Override
    public void collectConsumeHistory(long connectionId, String groupId) {
        kafkaConsumerGroupOperations.collectHistory(connectionId, groupId);
    }

    @Override
    public java.util.List<com.database.dto.kafka.KafkaConsumerMemberDto> getConsumerGroupMembers(long connectionId, String groupId) {
        return kafkaConsumerGroupOperations.getConsumerGroupMembers(connectionId, groupId);
    }

    @Override
    public org.springframework.data.domain.Page<com.database.model.KafkaConsumeHistory> listConsumeHistory(long connectionId, String groupId, java.time.LocalDateTime from, java.time.LocalDateTime to, int page, int size) {
        return kafkaConsumerGroupOperations.listHistory(connectionId, groupId, from, to, page, size);
    }

    @Override
    public java.util.List<com.database.dto.kafka.KafkaHistorySummaryBucketDto> consumeHistorySummary(long connectionId, String groupId, java.time.LocalDateTime from, java.time.LocalDateTime to, String granularity) {
        return kafkaConsumerGroupOperations.historySummary(connectionId, groupId, from, to, granularity);
    }
    // @AI-End x1Z4a 20260512 @@Qoder
}
