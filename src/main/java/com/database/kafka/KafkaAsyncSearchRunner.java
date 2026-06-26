package com.database.kafka;

import com.database.dto.kafka.KafkaMessageSearchPageDto;
import com.database.dto.kafka.KafkaMessageSearchParams;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * 异步执行消息搜索（避免同类自调用导致 @Async 失效）。
 */
@Service
@Slf4j
// @AI-Begin k5P3n 20260512 @@Qoder
public class KafkaAsyncSearchRunner {

    private final KafkaSearchTaskHolder taskHolder;
    private final KafkaMessageOperations messageOperations;

    public KafkaAsyncSearchRunner(KafkaSearchTaskHolder taskHolder, @Lazy KafkaMessageOperations messageOperations) {
        this.taskHolder = taskHolder;
        this.messageOperations = messageOperations;
    }

    @Async("kafkaTaskExecutor")
    public void runSearch(String taskId, KafkaMessageSearchParams params) {
        try {
            KafkaMessageSearchPageDto page = messageOperations.executeSearch(params);
            taskHolder.complete(taskId, page);
        } catch (Exception ex) {
            log.warn("异步 Kafka 消息搜索失败 taskId={}", taskId, ex);
            taskHolder.fail(taskId, ex.getMessage());
        }
    }
}
// @AI-End k5P3n 20260512 @@Qoder
