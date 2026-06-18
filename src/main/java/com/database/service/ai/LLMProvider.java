package com.database.service.ai;

import com.database.dto.ai.LLMConfig;
import com.database.dto.ai.LLMRequest;
import com.database.dto.ai.LLMResponse;
import com.database.dto.AIModelOptionDTO;
import com.database.model.ai.AIModelProviderRuntimeConfig;

import java.util.List;
import java.util.function.Consumer;

/**
 * LLM Provider接口
 */
public interface LLMProvider {
    /**
     * 获取Provider名称
     */
    String getName();
    
    /**
     * 调用LLM进行对话
     */
    LLMResponse chat(LLMRequest request);
    
    /**
     * 流式调用LLM进行对话
     * @param request LLM请求
     * @param onChunk 接收到数据块时的回调函数，参数为内容片段
     * @param onComplete 完成时的回调函数，参数为完整响应
     * @param onError 错误时的回调函数，参数为异常
     */
    void chatStream(LLMRequest request, Consumer<String> onChunk, Consumer<LLMResponse> onComplete, Consumer<Exception> onError);
    
    /**
     * 检查Provider是否可用
     */
    boolean isAvailable();
    
    /**
     * 获取Provider配置
     */
    LLMConfig getConfig();

    /**
     * 从 Provider API 查询可用模型列表
     */
    List<AIModelOptionDTO> listModels(AIModelProviderRuntimeConfig config);
}

