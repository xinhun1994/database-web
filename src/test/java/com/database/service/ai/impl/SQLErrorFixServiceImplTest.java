package com.database.service.ai.impl;

import com.database.dto.ai.*;
import com.database.exception.AiServiceException;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.ai.LLMProvider;
import com.database.service.ai.LLMProviderResolver;
import com.database.service.ai.SchemaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// @AI-Begin Tm4Rd 20260721 Claude
/**
 * {@link SQLErrorFixServiceImpl} 单测：验证多轮自动对话循环、规则线索注入、上限兜底与异常兜底。
 * 通过 Mockito 模拟 LLMProvider 链路，按调用次数返回不同响应以模拟"连续对话直到最终结论"。
 */
class SQLErrorFixServiceImplTest {

    private LLMProviderResolver resolver;
    private LLMProvider provider;
    private SchemaService schemaService;
    private ConnectionConfigRepository connectionConfigRepository;
    private SQLErrorFixServiceImpl service;

    @BeforeEach
    void setUp() {
        resolver = mock(LLMProviderResolver.class);
        provider = mock(LLMProvider.class);
        schemaService = mock(SchemaService.class);
        connectionConfigRepository = mock(ConnectionConfigRepository.class);
        service = new SQLErrorFixServiceImpl(resolver, schemaService, connectionConfigRepository);
    }

    /** 构造一个 MySQL 类型的修复请求 */
    private SQLErrorFixRequest mysqlRequest() {
        SQLErrorFixRequest req = new SQLErrorFixRequest();
        req.setConnectionId(1L);
        req.setSql("SELEC * FROM users");
        req.setErrorMessage("You have an error in your SQL syntax");
        return req;
    }

    /** 构造一个 MySQL 连接配置 */
    private ConnectionConfig mysqlConfig() {
        ConnectionConfig cfg = new ConnectionConfig();
        cfg.setId(1L);
        cfg.setDatabaseType("mysql");
        return cfg;
    }

    /** 拼装大模型返回的 JSON（含 needContinue 与 thought） */
    private String json(String analysis, String suggestion, String fixedSql,
                        boolean needContinue, String thought) {
        return "{"
                + "\"errorAnalysis\":\"" + analysis + "\","
                + "\"fixSuggestion\":\"" + suggestion + "\","
                + "\"fixedSql\":\"" + fixedSql + "\","
                + "\"needContinue\":" + needContinue + ","
                + "\"thought\":\"" + thought + "\""
                + "}";
    }

    private LLMResponse resp(String content) {
        LLMResponse r = new LLMResponse();
        r.setContent(content);
        return r;
    }

    @Test
    void multiturn_stops_when_needContinue_false() {
        when(connectionConfigRepository.findById(1L)).thenReturn(Optional.of(mysqlConfig()));
        when(provider.isAvailable()).thenReturn(true);
        when(resolver.getAvailableProvider()).thenReturn(provider);
        when(provider.chat(any(LLMRequest.class)))
                .thenReturn(resp(json("初步分析", "建议A", "", true, "第一轮思考")))
                .thenReturn(resp(json("最终分析", "最终建议", "SELECT * FROM users", false, "第二轮定论")));

        SQLErrorFixResponse response = service.analyzeAndFix(mysqlRequest());

        assertEquals(2, response.getAnalysisRounds());
        assertEquals("最终分析", response.getErrorAnalysis());
        assertEquals("SELECT * FROM users", response.getFixedSql());
        assertNotNull(response.getThoughtProcess());
        assertEquals(2, response.getThoughtProcess().size());
        verify(provider, times(2)).chat(any(LLMRequest.class));
    }

    @Test
    void multiturn_stops_at_max_rounds() {
        when(connectionConfigRepository.findById(1L)).thenReturn(Optional.of(mysqlConfig()));
        when(provider.isAvailable()).thenReturn(true);
        when(resolver.getAvailableProvider()).thenReturn(provider);
        // 每轮均要求继续，直至达到上限
        when(provider.chat(any(LLMRequest.class)))
                .thenReturn(resp(json("分析中", "建议", "", true, "继续思考")));

        SQLErrorFixResponse response = service.analyzeAndFix(mysqlRequest());

        assertEquals(8, response.getAnalysisRounds());
        verify(provider, times(8)).chat(any(LLMRequest.class));
    }

    @Test
    void rule_hit_injected_as_hint_into_first_round() {
        // ORA-00904 命中既有规则
        SQLErrorFixRequest req = mysqlRequest();
        req.setErrorMessage("ORA-00904: \"FOO\" invalid identifier");
        when(connectionConfigRepository.findById(1L)).thenReturn(Optional.of(mysqlConfig()));
        when(provider.isAvailable()).thenReturn(true);
        when(resolver.getAvailableProvider()).thenReturn(provider);
        when(provider.chat(any(LLMRequest.class)))
                .thenReturn(resp(json("最终分析", "建议", "", false, "定论")));

        service.analyzeAndFix(req);

        ArgumentCaptor<LLMRequest> captor = ArgumentCaptor.forClass(LLMRequest.class);
        verify(provider, atLeastOnce()).chat(captor.capture());
        String firstPrompt = captor.getAllValues().get(0).getMessages().stream()
                .filter(m -> "user".equals(m.getRole()))
                .findFirst()
                .map(Message::getContent)
                .orElse("");
        // 规则线索应被注入第一轮 prompt
        assertTrue(firstPrompt.contains("ORA-00904") || firstPrompt.contains("线索"),
                "第一轮 prompt 应包含规则线索，实际: " + firstPrompt);
    }

    @Test
    void redis_rejected() {
        ConnectionConfig redis = new ConnectionConfig();
        redis.setId(1L);
        redis.setDatabaseType("redis");
        when(connectionConfigRepository.findById(1L)).thenReturn(Optional.of(redis));

        AiServiceException ex = assertThrows(AiServiceException.class,
                () -> service.analyzeAndFix(mysqlRequest()));
        assertTrue(ex.getMessage().contains("Redis"));
        verify(provider, never()).chat(any(LLMRequest.class));
    }

    @Test
    void empty_sql_throws_badRequest() {
        SQLErrorFixRequest req = new SQLErrorFixRequest();
        req.setConnectionId(1L);
        req.setSql("  ");
        req.setErrorMessage("err");

        assertThrows(AiServiceException.class, () -> service.analyzeAndFix(req));
        verifyNoInteractions(provider);
    }

    @Test
    void first_round_exception_returns_fallback() {
        when(connectionConfigRepository.findById(1L)).thenReturn(Optional.of(mysqlConfig()));
        when(provider.isAvailable()).thenReturn(true);
        when(resolver.getAvailableProvider()).thenReturn(provider);
        when(provider.chat(any(LLMRequest.class))).thenThrow(new RuntimeException("AI 不可用"));

        SQLErrorFixResponse response = service.analyzeAndFix(mysqlRequest());

        assertNotNull(response.getErrorAnalysis());
        assertNotNull(response.getFixSteps());
        assertFalse(response.getFixSteps().isEmpty());
    }
}
// @AI-End Tm4Rd 20260721 Claude
