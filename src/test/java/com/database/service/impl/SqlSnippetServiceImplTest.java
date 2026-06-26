package com.database.service.impl;

import com.database.model.SqlSnippet;
import com.database.repository.SqlSnippetRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// @AI-Begin Sn9Tt 20260625 Claude
/**
 * {@link SqlSnippetServiceImpl} 单测：参数渲染只替换已声明占位、共享可见性委派。
 */
class SqlSnippetServiceImplTest {

    private SqlSnippetRepository repository;
    private SqlSnippetServiceImpl service;

    @BeforeEach
    void setUp() {
        repository = mock(SqlSnippetRepository.class);
        service = new SqlSnippetServiceImpl(repository);
    }

    private SqlSnippet snippet(String content, String paramsJson) {
        SqlSnippet s = new SqlSnippet();
        s.setId(1L);
        s.setContent(content);
        s.setParams(paramsJson);
        when(repository.findById(1L)).thenReturn(Optional.of(s));
        return s;
    }

    @Test
    void renderReplacesOnlyDeclaredPlaceholders() {
        snippet("SELECT * FROM t WHERE d > :startDate AND x = :evil", "[\"startDate\"]");
        Map<String, Object> values = new HashMap<>();
        values.put("startDate", "2020-01-01");
        values.put("evil", "1; DROP TABLE t");
        String rendered = service.render(1L, values);
        assertTrue(rendered.contains("d > 2020-01-01"));
        assertTrue(rendered.contains("x = :evil"), "未声明占位不应被替换");
    }

    @Test
    void renderLeavesUnprovidedDeclaredPlaceholder() {
        snippet("WHERE d > :startDate", "[\"startDate\"]");
        String rendered = service.render(1L, new HashMap<>());
        assertEquals("WHERE d > :startDate", rendered);
    }

    @Test
    void renderWithNoDeclaredParamsReturnsContentUnchanged() {
        snippet("SELECT 1", null);
        Map<String, Object> values = new HashMap<>();
        values.put("x", "y");
        assertEquals("SELECT 1", service.render(1L, values));
    }

    @Test
    void listAccessibleDelegatesToSharedQuery() {
        when(repository.findByOwnerUsernameOrSharedTrueOrderByUpdateTimeDesc(any()))
                .thenReturn(List.of(new SqlSnippet()));
        assertEquals(1, service.listAccessible().size());
        verify(repository).findByOwnerUsernameOrSharedTrueOrderByUpdateTimeDesc(any());
    }
}
// @AI-End Sn9Tt 20260625 Claude
