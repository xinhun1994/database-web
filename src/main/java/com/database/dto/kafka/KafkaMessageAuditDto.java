package com.database.dto.kafka;

import lombok.Data;

import java.time.LocalDateTime;

// @AI-Begin p8Hn3 20260909 Claude
/**
 * Kafka 消息删除审计记录（kafka_message_audit）对外只读视图
 */
@Data
public class KafkaMessageAuditDto {

    /** 审计记录主键 */
    private Long id;

    /** Topic 名称 */
    private String topic;

    /** 分区编号 */
    private Integer partitionNum;

    /** 最后被删除消息的 offset（= beforeOffset - 1） */
    private Long offset;

    /** 删除到位点之前：offset 严格小于该值的消息已被前缀删除 */
    private Long beforeOffset;

    /** 删除操作人 */
    private String deletedBy;

    /** 删除原因 */
    private String reason;

    /** 删除时间 */
    private LocalDateTime deletedAt;
}
// @AI-End p8Hn3 20260909 Claude
