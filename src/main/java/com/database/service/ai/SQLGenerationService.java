package com.database.service.ai;

import com.database.dto.ai.SQLGenerationRequest;
import com.database.dto.ai.SQLGenerationResponse;

/**
 * SQL生成服务接口
 */
public interface SQLGenerationService {

    /**
     * 根据自然语言需求生成SQL
     */
    SQLGenerationResponse generateSQL(SQLGenerationRequest request);
}

