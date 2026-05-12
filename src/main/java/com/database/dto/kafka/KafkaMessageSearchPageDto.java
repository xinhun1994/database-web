package com.database.dto.kafka;

import lombok.Data;

import java.util.List;

@Data
public class KafkaMessageSearchPageDto {
    private List<KafkaMessageRecordDto> records;
    private long total;
    private int current;
    private int size;
    /** 为 true 表示至少还有一条后续匹配（总条数未完全枚举），分页 total 为下界 */
    private boolean hasMore;
}
