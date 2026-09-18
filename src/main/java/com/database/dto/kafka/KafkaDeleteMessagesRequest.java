package com.database.dto.kafka;

import lombok.Data;

import javax.validation.Valid;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotEmpty;
import java.util.List;

@Data
public class KafkaDeleteMessagesRequest {
    // @AI-Begin x4D8g 20260909 Claude
    /** 按分区指定的前缀删除位点列表，至少一项 */
    @NotEmpty(message = "partitions 不能为空")
    @Valid
    private List<KafkaPartitionDeleteSpecDto> partitions;

    /** 删除原因，审计留痕必填 */
    @NotBlank(message = "删除原因必填")
    private String reason;
    // @AI-End x4D8g 20260909 Claude
    // @AI-Begin q3W8n 20260512 @@Qoder
    /** 多 SASL 用户时的下标，缺省为 0 */
    private Integer saslUserIndex;
    // @AI-End q3W8n 20260512 @@Qoder
}
