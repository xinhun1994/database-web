package com.database.service;

import com.database.dto.AIModelSettingsDTO;
import com.database.dto.AIModelListModelsRequestDTO;
import com.database.dto.AIModelOptionDTO;
import com.database.model.ai.AIModelProviderRuntimeConfig;

import java.util.List;

public interface AIModelConfigService {

    AIModelSettingsDTO getSettingsForAdmin();

    void updateSettings(AIModelSettingsDTO dto);

    boolean isEnabled();

    String getDefaultProvider();

    AIModelProviderRuntimeConfig getProviderConfig(String providerName);

    boolean isSqlGenerationEnabled();

    boolean isSqlOptimizationEnabled();

    boolean isQueryAnalysisEnabled();

    boolean isChatEnabled();

    boolean isSqlAuditEnabled();

    boolean isErrorFixEnabled();

    boolean isAutocompleteEnabled();

    boolean isInsightsEnabled();

    boolean isAuditEnforceOnExecute();

    /** 测试指定 Provider 连通性 */
    void testProvider(String providerName);

    /** 从 Provider API 查询可用模型列表 */
    List<AIModelOptionDTO> listModels(AIModelListModelsRequestDTO request);
}
