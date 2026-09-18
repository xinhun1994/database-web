package com.database.dto.kafka;

import lombok.Data;

import java.util.List;

// @AI-Begin m4Vq7 20260909 Claude
/**
 * 一次消息前缀删除请求的逐分区结果汇总
 */
@Data
public class KafkaDeleteMessagesResultDto {

    /** 每分区删除结果，顺序与请求一致 */
    private List<KafkaPartitionDeleteResultDto> results;

    /** 删除成功的分区数 */
    private int successCount;

    /** 删除失败的分区数 */
    private int failureCount;
}
// @AI-End m4Vq7 20260909 Claude
