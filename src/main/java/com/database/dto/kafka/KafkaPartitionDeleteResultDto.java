package com.database.dto.kafka;

import lombok.Data;

// @AI-Begin d9Kx2 20260909 Claude
/**
 * 单个分区的消息前缀删除结果
 */
@Data
public class KafkaPartitionDeleteResultDto {

    /** 分区编号 */
    private int partition;

    /** 请求的删除位点（删除 offset 严格小于该值的消息） */
    private long requestedBeforeOffset;

    /** broker 返回的实际低水位，可能与请求位点不同；失败时为 null */
    private Long lowWatermark;

    /** 该分区是否删除成功 */
    private boolean success;

    /** 失败原因（成功时为 null） */
    private String errorMessage;
}
// @AI-End d9Kx2 20260909 Claude
