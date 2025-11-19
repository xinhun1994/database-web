package com.database.service.ai;

import com.database.dto.ai.SQLAutocompleteRequest;
import com.database.dto.ai.SQLAutocompleteResponse;

/**
 * SQL智能补全服务
 */
public interface SQLAutocompleteService {
    
    /**
     * 根据上下文获取AI补全建议
     */
    SQLAutocompleteResponse getSuggestions(SQLAutocompleteRequest request);
}


