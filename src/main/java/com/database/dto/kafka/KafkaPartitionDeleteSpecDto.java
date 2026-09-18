package com.database.dto.kafka;

import lombok.Data;

import javax.validation.constraints.Min;

@Data
public class KafkaPartitionDeleteSpecDto {
    // @AI-Begin f7H2j 20260909 Claude
    /** 分区编号，从 0 开始 */
    @Min(value = 0, message = "分区编号不能为负")
    private int partition;

    /** 删除 offset 严格小于该值的所有记录（Kafka prefix delete） */
    @Min(value = 1, message = "beforeOffset 必须大于 0")
    private long beforeOffset;
    // @AI-End f7H2j 20260909 Claude
}
