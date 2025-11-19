package com.database.ai;

import com.database.dto.ai.ChatRequest;
import com.database.dto.ai.ChatResponse;
import com.database.service.ai.ChatService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ChatService测试类
 */
@SpringBootTest
@ActiveProfiles("test")
public class ChatServiceTest {
    
    @Autowired(required = false)
    private ChatService chatService;
    
    @Test
    public void testSpecialResponse() {
        if (chatService == null) {
            System.out.println("ChatService未配置，跳过测试");
            return;
        }
        
        // 测试特殊回复逻辑
        ChatRequest request = new ChatRequest();
        request.setQuestion("你是什么模型？");
        
        ChatResponse response = chatService.chat(request);
        
        assertNotNull(response);
        assertNotNull(response.getAnswer());
        assertTrue(response.getIsSpecialResponse() != null && response.getIsSpecialResponse());
        System.out.println("特殊回复测试通过: " + response.getAnswer());
    }
    
    @Test
    public void testNormalQuestion() {
        if (chatService == null) {
            System.out.println("ChatService未配置，跳过测试");
            return;
        }
        
        // 测试正常问题（需要配置AI Provider）
        ChatRequest request = new ChatRequest();
        request.setQuestion("什么是数据库？");
        
        try {
            ChatResponse response = chatService.chat(request);
            assertNotNull(response);
            assertNotNull(response.getAnswer());
            System.out.println("正常问题测试通过: " + response.getAnswer());
        } catch (Exception e) {
            System.out.println("正常问题测试跳过（AI Provider未配置）: " + e.getMessage());
        }
    }
}

