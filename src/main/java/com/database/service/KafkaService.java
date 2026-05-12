package com.database.service;

import com.database.dto.kafka.KafkaAsyncSearchAcceptedDto;
import com.database.dto.kafka.KafkaAsyncSearchStatusDto;
import com.database.dto.kafka.KafkaConsumerGroupSummaryDto;
import com.database.dto.kafka.KafkaConsumerMemberDto;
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

    void deleteMessages(long connectionId, String topic, KafkaDeleteMessagesRequest request);

    void resendMessages(long connectionId, KafkaResendBatchRequest request);

    List<KafkaConsumerGroupSummaryDto> listConsumerGroups(long connectionId);

    List<KafkaPartitionLagDto> getConsumerGroupOffsets(long connectionId, String groupId, boolean recordHistory);

    void collectConsumeHistory(long connectionId, String groupId);

    List<KafkaConsumerMemberDto> getConsumerGroupMembers(long connectionId, String groupId);

    Page<KafkaConsumeHistory> listConsumeHistory(long connectionId, String groupId, LocalDateTime from, LocalDateTime to, int page, int size);

    List<KafkaHistorySummaryBucketDto> consumeHistorySummary(long connectionId, String groupId, LocalDateTime from, LocalDateTime to, String granularity);
    // @AI-End v6Y2x 20260512 @@Qoder
}
