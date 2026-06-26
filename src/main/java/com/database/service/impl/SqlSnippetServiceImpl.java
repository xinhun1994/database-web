package com.database.service.impl;

import com.database.model.SqlSnippet;
import com.database.repository.SqlSnippetRepository;
import com.database.service.SqlSnippetService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// @AI-Begin Sn4Im 20260625 Claude
/**
 * {@link SqlSnippetService} 实现：CRUD（owner 隔离）+ 仅替换已声明占位的参数渲染。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SqlSnippetServiceImpl implements SqlSnippetService {

    private final SqlSnippetRepository repository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    @Transactional
    public SqlSnippet create(SqlSnippet snippet) {
        snippet.setId(null);
        snippet.setOwnerUsername(currentUsername());
        if (snippet.getShared() == null) {
            snippet.setShared(false);
        }
        return repository.save(snippet);
    }

    @Override
    @Transactional
    public SqlSnippet update(Long id, SqlSnippet snippet) {
        SqlSnippet existing = requireOwned(id);
        existing.setName(snippet.getName());
        existing.setContent(snippet.getContent());
        existing.setTags(snippet.getTags());
        existing.setGroupName(snippet.getGroupName());
        existing.setShared(snippet.getShared() != null ? snippet.getShared() : existing.getShared());
        existing.setParams(snippet.getParams());
        return repository.save(existing);
    }

    @Override
    @Transactional
    public void delete(Long id) {
        requireOwned(id);
        repository.deleteById(id);
    }

    @Override
    public List<SqlSnippet> listMine() {
        return repository.findByOwnerUsernameOrderByUpdateTimeDesc(currentUsername());
    }

    @Override
    public List<SqlSnippet> listAccessible() {
        return repository.findByOwnerUsernameOrSharedTrueOrderByUpdateTimeDesc(currentUsername());
    }

    @Override
    public String render(Long id, Map<String, Object> paramValues) {
        SqlSnippet snippet = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("SQL 片段不存在"));
        return renderParams(snippet.getContent(), declaredParams(snippet.getParams()), paramValues);
    }

    /**
     * 仅替换已声明占位 :name，未声明的占位保持原样，避免任意注入。
     */
    private String renderParams(String content, List<String> declared, Map<String, Object> values) {
        if (content == null || declared == null || declared.isEmpty() || values == null) {
            return content;
        }
        String result = content;
        for (String name : declared) {
            if (!values.containsKey(name)) {
                continue;
            }
            Object v = values.get(name);
            result = result.replace(":" + name, v == null ? "" : String.valueOf(v));
        }
        return result;
    }

    /**
     * 解析声明的占位名（JSON 数组）。
     */
    private List<String> declaredParams(String paramsJson) {
        if (paramsJson == null || paramsJson.trim().isEmpty()) {
            return new ArrayList<>();
        }
        try {
            return objectMapper.readValue(paramsJson, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            log.warn("解析片段声明占位失败: {}", e.getMessage());
            return new ArrayList<>();
        }
    }

    private SqlSnippet requireOwned(Long id) {
        SqlSnippet existing = repository.findById(id)
                .orElseThrow(() -> new RuntimeException("SQL 片段不存在"));
        String user = currentUsername();
        if (user == null || !user.equals(existing.getOwnerUsername())) {
            throw new AccessDeniedException("只能操作自己的 SQL 片段");
        }
        return existing;
    }

    private String currentUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : null;
    }
}
// @AI-End Sn4Im 20260625 Claude
