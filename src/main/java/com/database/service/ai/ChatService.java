package com.database.service.ai;

import com.database.dto.ai.ChatRequest;
import com.database.dto.ai.ChatResponse;

import java.util.function.Consumer;

/**
 * 智能问答服务接口
 */
public interface ChatService {
    /**
     * 处理用户问题并返回回答
     */
    ChatResponse chat(ChatRequest request);
    
    /**
     * 流式处理用户问题
     * @param request 聊天请求
     * @param onChunk 接收到内容片段时的回调
     * @param onComplete 完成时的回调，参数为完整响应
     * @param onError 错误时的回调
     */
    void chatStream(ChatRequest request, Consumer<String> onChunk, Consumer<ChatResponse> onComplete, Consumer<Exception> onError);
}

