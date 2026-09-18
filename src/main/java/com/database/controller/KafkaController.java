package com.database.controller;

import com.database.annotation.RequireResourceAccess;
import com.database.annotation.RequireRole;
import com.database.common.Result;
import com.database.dto.kafka.*;
import com.database.model.KafkaConsumeHistory;
import com.database.service.KafkaService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/kafka")
@RequiredArgsConstructor
// @AI-Begin Bd1Ct 20260625 Claude
// 类级资源授权：各连接维度方法首参为 connectionId，默认 READ；写操作方法另声明 WRITE
@RequireResourceAccess(permission = "READ")
// @AI-End Bd1Ct 20260625 Claude
public class KafkaController {

    private final KafkaService kafkaService;

    // @AI-Begin z8k1j 20260512 @@Qoder
    @GetMapping("/{connectionId}/topics")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<List<KafkaTopicInfoDto>> listTopics(@PathVariable long connectionId) {
        return Result.success(kafkaService.listTopics(connectionId));
    }

    @GetMapping("/{connectionId}/topics/{topicName}")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<KafkaTopicInfoDto> getTopic(@PathVariable long connectionId,
                                              @PathVariable String topicName) {
        return Result.success(kafkaService.getTopic(connectionId, topicName));
    }

    @PostMapping("/{connectionId}/topics")
    @RequireRole({"ADMIN", "EXECUTE"})
    // @AI-Begin Bd2Ct 20260625 Claude
    @RequireResourceAccess(permission = "WRITE")
    // @AI-End Bd2Ct 20260625 Claude
    public Result<Void> createTopic(@PathVariable long connectionId,
                                    @Valid @RequestBody KafkaTopicRequest request) {
        kafkaService.createTopic(connectionId, request);
        return Result.success(null);
    }

    @PutMapping("/{connectionId}/topics/{topicName}")
    @RequireRole({"ADMIN", "EXECUTE"})
    // @AI-Begin Bd3Ct 20260625 Claude
    @RequireResourceAccess(permission = "WRITE")
    // @AI-End Bd3Ct 20260625 Claude
    public Result<Void> updateTopic(@PathVariable long connectionId,
                                    @PathVariable String topicName,
                                    @Valid @RequestBody KafkaTopicRequest request) {
        kafkaService.updateTopic(connectionId, topicName, request);
        return Result.success(null);
    }

    @DeleteMapping("/{connectionId}/topics/{topicName}")
    @RequireRole({"ADMIN", "EXECUTE"})
    // @AI-Begin Bd4Ct 20260625 Claude
    @RequireResourceAccess(permission = "WRITE")
    // @AI-End Bd4Ct 20260625 Claude
    public Result<Void> deleteTopic(@PathVariable long connectionId,
                                     @PathVariable String topicName) {
        kafkaService.deleteTopic(connectionId, topicName);
        return Result.success(null);
    }
    // @AI-End z8k1j 20260512 @@Qoder

    // @AI-Begin y2H5b 20260512 @@Qoder
    @GetMapping("/{connectionId}/topics/{topic}/messages")
    @RequireRole({"ADMIN", "EXECUTE"})
    public ResponseEntity<Result<?>> searchMessages(
        @PathVariable long connectionId,
        @PathVariable String topic,
        @RequestParam(required = false) Integer partition,
        @RequestParam(required = false) Long offsetFrom,
        @RequestParam(required = false) Long offsetTo,
        @RequestParam(required = false) Long startTime,
        @RequestParam(required = false) Long endTime,
        @RequestParam(required = false) String key,
        @RequestParam(required = false) String value,
        @RequestParam(required = false, defaultValue = "1") int page,
        @RequestParam(required = false, defaultValue = "20") int size,
        @RequestParam(required = false, defaultValue = "0") int saslUserIndex) {

        KafkaMessageSearchParams params = KafkaMessageSearchParams.builder()
            .connectionId(connectionId)
            .topic(topic)
            .partition(partition)
            .offsetFrom(offsetFrom)
            .offsetTo(offsetTo)
            .startTime(startTime)
            .endTime(endTime)
            .key(key)
            .value(value)
            .page(page)
            .size(size)
            .saslUserIndex(saslUserIndex)
            .build();

        if (kafkaService.shouldAsyncSearch(params)) {
            KafkaAsyncSearchAcceptedDto accepted = kafkaService.startAsyncMessageSearch(params);
            return ResponseEntity.status(202).body(Result.accepted(accepted));
        }
        return ResponseEntity.ok(Result.success(kafkaService.searchMessagesSync(params)));
    }

    @GetMapping("/search/{taskId}/status")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<KafkaAsyncSearchStatusDto> searchTaskStatus(@PathVariable String taskId) {
        return Result.success(kafkaService.getMessageSearchStatus(taskId));
    }

    @PostMapping("/{connectionId}/topics/{topic}/messages")
    @RequireRole({"ADMIN", "EXECUTE"})
    // @AI-Begin Bd5Ct 20260625 Claude
    @RequireResourceAccess(permission = "WRITE")
    // @AI-End Bd5Ct 20260625 Claude
    public Result<KafkaProduceBatchResponseDto> produceMessages(
        @PathVariable long connectionId,
        @PathVariable String topic,
        @Valid @RequestBody KafkaProduceBatchRequest request) {
        return Result.success(kafkaService.produceMessages(connectionId, topic, request));
    }

    @DeleteMapping("/{connectionId}/topics/{topic}/messages")
    @RequireRole({"ADMIN", "EXECUTE"})
    // @AI-Begin Bd6Ct 20260625 Claude
    @RequireResourceAccess(permission = "WRITE")
    // @AI-End Bd6Ct 20260625 Claude
    // @AI-Begin v9K4s 20260909 Claude
    public Result<KafkaDeleteMessagesResultDto> deleteMessages(
        @PathVariable long connectionId,
        @PathVariable String topic,
        @Valid @RequestBody KafkaDeleteMessagesRequest request) {
        return Result.success(kafkaService.deleteMessages(connectionId, topic, request));
    }
    // @AI-End v9K4s 20260909 Claude

    // @AI-Begin w3P7n 20260909 Claude
    @GetMapping("/{connectionId}/message-audits")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<Page<KafkaMessageAuditDto>> messageAudits(
        @PathVariable long connectionId,
        @RequestParam(required = false) String topic,
        @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss") LocalDateTime from,
        @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss") LocalDateTime to,
        @RequestParam(required = false, defaultValue = "1") int page,
        @RequestParam(required = false, defaultValue = "20") int size) {
        return Result.success(kafkaService.listDeleteAudits(connectionId, topic, from, to, page, size));
    }
    // @AI-End w3P7n 20260909 Claude

    @PostMapping("/{connectionId}/messages/resend")
    @RequireRole({"ADMIN", "EXECUTE"})
    // @AI-Begin Bd7Ct 20260625 Claude
    @RequireResourceAccess(permission = "WRITE")
    // @AI-End Bd7Ct 20260625 Claude
    public Result<Void> resendMessages(
        @PathVariable long connectionId,
        @Valid @RequestBody KafkaResendBatchRequest request) {
        kafkaService.resendMessages(connectionId, request);
        return Result.success(null);
    }

    @GetMapping("/{connectionId}/consumer-groups")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<List<KafkaConsumerGroupSummaryDto>> consumerGroups(@PathVariable long connectionId) {
        return Result.success(kafkaService.listConsumerGroups(connectionId));
    }

    @GetMapping("/{connectionId}/consumer-groups/{groupId}/offsets")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<List<KafkaPartitionLagDto>> consumerGroupOffsets(
        @PathVariable long connectionId,
        @PathVariable String groupId,
        @RequestParam(required = false, defaultValue = "true") boolean recordHistory) {
        return Result.success(kafkaService.getConsumerGroupOffsets(connectionId, groupId, recordHistory));
    }

    @GetMapping("/{connectionId}/consumer-groups/{groupId}/members")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<List<KafkaConsumerMemberDto>> consumerGroupMembers(
        @PathVariable long connectionId,
        @PathVariable String groupId) {
        return Result.success(kafkaService.getConsumerGroupMembers(connectionId, groupId));
    }

    @PostMapping("/{connectionId}/history/collect")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<Void> collectHistory(
        @PathVariable long connectionId,
        @RequestParam String groupId) {
        kafkaService.collectConsumeHistory(connectionId, groupId);
        return Result.success(null);
    }

    @GetMapping("/{connectionId}/history")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<Page<KafkaConsumeHistory>> history(
        @PathVariable long connectionId,
        @RequestParam(required = false) String groupId,
        @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss") LocalDateTime from,
        @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss") LocalDateTime to,
        @RequestParam(required = false, defaultValue = "1") int page,
        @RequestParam(required = false, defaultValue = "20") int size) {
        return Result.success(kafkaService.listConsumeHistory(connectionId, groupId, from, to, page, size));
    }

    @GetMapping("/{connectionId}/history/summary")
    @RequireRole({"ADMIN", "EXECUTE"})
    public Result<List<KafkaHistorySummaryBucketDto>> historySummary(
        @PathVariable long connectionId,
        @RequestParam(required = false) String groupId,
        @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss") LocalDateTime from,
        @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss") LocalDateTime to,
        @RequestParam(required = false, defaultValue = "hour") String granularity) {
        return Result.success(kafkaService.consumeHistorySummary(connectionId, groupId, from, to, granularity));
    }
    // @AI-End y2H5b 20260512 @@Qoder
}
