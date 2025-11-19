package com.database.dto.ai;

import lombok.Data;

import java.util.List;

/**
 * SQL智能补全响应
 */
@Data
public class SQLAutocompleteResponse {
    private List<CompletionSuggestion> suggestions;
}


