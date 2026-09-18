package com.database.service;

import com.database.dto.kafka.KafkaAsyncSearchAcceptedDto;
import com.database.dto.kafka.KafkaAsyncSearchStatusDto;
import com.database.dto.kafka.KafkaConsumerGroupSummaryDto;
import com.database.dto.kafka.KafkaConsumerMemberDto;
// @AI-Begin k8M3q 20260909 Claude
import com.database.dto.kafka.KafkaDeleteMessagesResultDto;
import com.database.dto.kafka.KafkaMessageAuditDto;
// @AI-End k8M3q 20260909 Claude
import com.database.dto.kafka.KafkaDeleteMessagesRequest;
import com.database.dto.kafka.KafkaHistorySummaryBucketDto;
import com.database.dto.kafka.KafkaMessageSearchPageDto;
import com.database.dto.kafka.KafkaMessageSearchParams;
import com.database.dto.kafka.KafkaPartitionLagDto;
import com.database.dto.kafka.KafkaProduceBatchRequest;
import com.database.dto.kafka.KafkaProduceBatchResponseDto;
import com.database.dto.kafka.KafkaResendBatchRequest;
import com.database.dto.kafka.KafkaTopicInfoDto;
import com.database.dto.kafka.KafkaTopicRequest;
import com.database.model.KafkaConsumeHistory;
import org.springframework.data.domain.Page;

import java.time.LocalDateTime;
import java.util.List;

public interface KafkaService {

    List<KafkaTopicInfoDto> listTopics(long connectionId);

    KafkaTopicInfoDto getTopic(long connectionId, String topicName);

    void createTopic(long connectionId, KafkaTopicRequest request);

    void updateTopic(long connectionId, String topicName, KafkaTopicRequest request);

    void deleteTopic(long connectionId, String topicName);

    // @AI-Begin v6Y2x 20260512 @@Qoder
    KafkaMessageSearchPageDto searchMessagesSync(KafkaMessageSearchParams params);

    boolean shouldAsyncSearch(KafkaMessageSearchParams params);

    KafkaAsyncSearchAcceptedDto startAsyncMessageSearch(KafkaMessageSearchParams params);

    KafkaAsyncSearchStatusDto getMessageSearchStatus(String taskId);

    KafkaProduceBatchResponseDto produceMessages(long connectionId, String topic, KafkaProduceBatchRequest request);

    // @AI-Begin u5H9t 20260909 Claude
    KafkaDeleteMessagesResultDto deleteMessages(long connectionId, String topic, KafkaDeleteMessagesRequest request);

    /** 分页查询消息删除审计记录；topic 为空时查该连接全部 Topic */
    Page<KafkaMessageAuditDto> listDeleteAudits(long connectionId, String topic, LocalDateTime from, LocalDateTime to, int page, int size);
    // @AI-End u5H9t 20260909 Claude

    void resendMessages(long connectionId, KafkaResendBatchRequest request);

    List<KafkaConsumerGroupSummaryDto> listConsumerGroups(long connectionId);

    List<KafkaPartitionLagDto> getConsumerGroupOffsets(long connectionId, String groupId, boolean recordHistory);

    void collectConsumeHistory(long connectionId, String groupId);

    List<KafkaConsumerMemberDto> getConsumerGroupMembers(long connectionId, String groupId);

    Page<KafkaConsumeHistory> listConsumeHistory(long connectionId, String groupId, LocalDateTime from, LocalDateTime to, int page, int size);

    List<KafkaHistorySummaryBucketDto> consumeHistorySummary(long connectionId, String groupId, LocalDateTime from, LocalDateTime to, String granularity);
    // @AI-End v6Y2x 20260512 @@Qoder
}
