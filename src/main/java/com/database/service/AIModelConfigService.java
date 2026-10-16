package com.database.service;

import com.database.dto.AIModelSettingsDTO;
import com.database.dto.AIModelListModelsRequestDTO;
import com.database.dto.AIModelOptionDTO;
import com.database.dto.AIModelTestRequestDTO;
// @AI-Begin d3Wq7 20260929 Claude Code
import com.database.model.ai.AIModelProviderEntry;
// @AI-End d3Wq7 20260929 Claude Code

import java.util.List;

public interface AIModelConfigService {

    AIModelSettingsDTO getSettingsForAdmin();

    void updateSettings(AIModelSettingsDTO dto);

    boolean isEnabled();

    String getDefaultProvider();

    // @AI-Begin d3Wq7 20260929 Claude Code
    /** 有序 Provider 条目列表（顺序即默认项不可用时的兜底优先级） */
    List<AIModelProviderEntry> listProviderEntries();
    // @AI-End d3Wq7 20260929 Claude Code

    boolean isSqlGenerationEnabled();

    boolean isSqlOptimizationEnabled();

    boolean isQueryAnalysisEnabled();

    boolean isChatEnabled();

    // @AI-Begin Af9aG 20261015 Claude Code
    /** Agent 对话（可操作数据库）开关 */
    boolean isAgentEnabled();
    // @AI-End Af9aG 20261015 Claude Code

    boolean isSqlAuditEnabled();

    boolean isErrorFixEnabled();

    boolean isAutocompleteEnabled();

    boolean isInsightsEnabled();

    boolean isAuditEnforceOnExecute();

    // @AI-Begin d3Wq7 20260929 Claude Code
    /** 测试指定 Provider 条目连通性；条目尚未保存时以请求内联参数为准 */
    void testProvider(AIModelTestRequestDTO request);
    // @AI-End d3Wq7 20260929 Claude Code

    /** 从 Provider API 查询可用模型列表 */
    List<AIModelOptionDTO> listModels(AIModelListModelsRequestDTO request);
}
