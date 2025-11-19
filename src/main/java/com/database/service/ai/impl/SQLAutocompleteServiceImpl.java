package com.database.service.ai.impl;

import com.database.dto.ai.*;
import com.database.enums.DatabaseType;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.ai.LLMProvider;
import com.database.service.ai.SQLAutocompleteService;
import com.database.service.ai.SchemaService;
import com.database.exception.AiServiceException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * SQL智能补全服务实现
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SQLAutocompleteServiceImpl implements SQLAutocompleteService {
    
    private final List<LLMProvider> llmProviders;
    private final SchemaService schemaService;
    private final ConnectionConfigRepository connectionConfigRepository;
    
    @Value("${ai.default-provider:doubao}")
    private String defaultProvider;
    
    @Override
    public SQLAutocompleteResponse getSuggestions(SQLAutocompleteRequest request) {
        String context = request.getContext();
        if (StringUtils.isBlank(context)) {
            throw new IllegalArgumentException("上下文不能为空");
        }
        
        ConnectionConfig config = connectionConfigRepository.findById(request.getConnectionId())
                .orElseThrow(() -> AiServiceException.notFound("连接配置不存在"));
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        
        List<CompletionSuggestion> suggestions = new ArrayList<>();
        suggestions.addAll(buildRuleBasedSuggestions(context, dbType));
        suggestions.addAll(buildSchemaSuggestions(request));
        suggestions.addAll(buildAISuggestions(request, dbType));
        
        SQLAutocompleteResponse response = new SQLAutocompleteResponse();
        response.setSuggestions(deduplicateSuggestions(suggestions));
        return response;
    }
    
    private List<CompletionSuggestion> buildRuleBasedSuggestions(String context, DatabaseType dbType) {
        List<CompletionSuggestion> suggestions = new ArrayList<>();
        String upper = context.trim().toUpperCase(Locale.ROOT);
        
        if (upper.matches(".*SELECT\\s+$")) {
            suggestions.add(createSuggestion("COUNT(*)", "COUNT(*)", "FUNCTION", "统计行数", "快速统计当前结果集的数量"));
            suggestions.add(createSuggestion("DISTINCT 列名", "DISTINCT ", "KEYWORD", "去重查询", "在列名前添加 DISTINCT 以去除重复值"));
        }
        if (upper.matches(".*FROM\\s+$")) {
            suggestions.add(createSuggestion("表名", "", "TABLE", "选择数据源", "输入表名以指定查询数据源"));
        }
        if (upper.matches(".*WHERE\\s+$")) {
            suggestions.add(createSuggestion("列名 = ?", " = ?", "SNIPPET", "添加过滤条件", "使用参数化条件以避免SQL注入"));
            suggestions.add(createSuggestion("BETWEEN ? AND ?", "BETWEEN ? AND ?", "SNIPPET", "范围过滤", "筛选位于特定范围内的数据"));
        }
        if (upper.matches(".*(JOIN|INNER JOIN|LEFT JOIN|RIGHT JOIN)\\s+$")) {
            suggestions.add(createSuggestion("ON A.id = B.a_id", "ON  = ", "SNIPPET", "补充JOIN条件", "在连接后添加ON条件以减少笛卡尔积"));
        }
        if (!upper.contains("ORDER BY")) {
            suggestions.add(createSuggestion("ORDER BY 列名", "ORDER BY ", "KEYWORD", "排序结果集", "按指定列排序，支持 ASC/DESC"));
        }
        if (dbType == DatabaseType.MYSQL && !upper.contains("LIMIT")) {
            suggestions.add(createSuggestion("LIMIT 100", "LIMIT 100", "KEYWORD", "限制行数", "限制返回的记录数量，避免全表扫描"));
        }
        return suggestions;
    }
    
    private List<CompletionSuggestion> buildSchemaSuggestions(SQLAutocompleteRequest request) {
        List<CompletionSuggestion> suggestions = new ArrayList<>();
        try {
            List<Map<String, Object>> tables = schemaService.getTables(request.getConnectionId());
            for (Map<String, Object> table : tables) {
                String tableName = (String) table.get("tableName");
                if (StringUtils.isBlank(tableName)) {
                    continue;
                }
                suggestions.add(createSuggestion(
                        tableName,
                        tableName,
                        "TABLE",
                        "表",
                        "来自当前连接的表: " + tableName
                ));
                
                Map<String, Object> structure = schemaService.getTableStructure(request.getConnectionId(), tableName);
                if (structure == null) {
                    continue;
                }
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> columns = (List<Map<String, Object>>) structure.get("columns");
                if (columns == null) {
                    continue;
                }
                for (Map<String, Object> column : columns) {
                    String columnName = (String) column.get("columnName");
                    if (StringUtils.isBlank(columnName)) {
                        continue;
                    }
                    suggestions.add(createSuggestion(
                            columnName,
                            columnName,
                            "COLUMN",
                            "字段",
                            String.format("%s.%s (%s)", tableName, columnName, column.getOrDefault("typeName", ""))
                    ));
                }
            }
        } catch (Exception e) {
            log.warn("加载Schema补全信息失败: {}", e.getMessage());
        }
        return suggestions;
    }
    
    private List<CompletionSuggestion> buildAISuggestions(SQLAutocompleteRequest request, DatabaseType dbType) {
        try {
            LLMProvider provider = getLLMProvider();
            if (provider == null) {
                log.debug("LLM Provider不可用，跳过AI补全");
                return Collections.emptyList();
            }
            
            StringBuilder prompt = new StringBuilder();
            prompt.append("你是一名数据库SQL专家，请根据当前上下文提供3-5条SQL补全建议。\n");
            prompt.append("数据库类型: ").append(dbType.getCode()).append("\n");
            prompt.append("光标所在行: ").append(request.getPosition().getLine()).append(", 列: ").append(request.getPosition().getColumn()).append("\n\n");
            prompt.append("当前SQL上下文:\n").append(request.getContext()).append("\n\n");
            
            try {
                String schemaPrompt = schemaService.getSchemaPrompt(request.getConnectionId());
                prompt.append("数据库Schema信息:\n").append(schemaPrompt).append("\n\n");
            } catch (Exception e) {
                log.debug("获取Schema信息失败，忽略: {}", e.getMessage());
            }
            
            prompt.append("请返回JSON数组，格式如下：\n");
            prompt.append("[\n");
            prompt.append("  {\n");
            prompt.append("    \"label\": \"建议标题\",\n");
            prompt.append("    \"insertText\": \"插入文本\",\n");
            prompt.append("    \"kind\": \"KEYWORD|TABLE|COLUMN|SNIPPET\",\n");
            prompt.append("    \"detail\": \"简要说明\",\n");
            prompt.append("    \"documentation\": \"更详细的提示\"\n");
            prompt.append("  }\n");
            prompt.append("]\n");
            prompt.append("只返回JSON数组。");
            
            LLMRequest llmRequest = new LLMRequest();
            llmRequest.setMessages(Arrays.asList(
                    new Message("system", "你是一名资深数据库顾问，擅长根据上下文提供SQL补全建议。"),
                    new Message("user", prompt.toString())
            ));
            
            LLMResponse llmResponse = provider.chat(llmRequest);
            return parseSuggestions(llmResponse.getContent());
        } catch (Exception e) {
            log.warn("AI补全失败: {}", e.getMessage());
            return Collections.emptyList();
        }
    }
    
    @SuppressWarnings("unchecked")
    private List<CompletionSuggestion> parseSuggestions(String content) {
        if (StringUtils.isBlank(content)) {
            return Collections.emptyList();
        }
        try {
            String json = content.trim();
            if (json.startsWith("```json")) {
                json = json.substring(7);
            }
            if (json.startsWith("```")) {
                json = json.substring(3);
            }
            if (json.endsWith("```")) {
                json = json.substring(0, json.length() - 3);
            }
            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            List<Map<String, Object>> items = mapper.readValue(json, List.class);
            List<CompletionSuggestion> suggestions = new ArrayList<>();
            for (Map<String, Object> item : items) {
                CompletionSuggestion suggestion = new CompletionSuggestion();
                suggestion.setLabel((String) item.get("label"));
                suggestion.setInsertText((String) item.get("insertText"));
                suggestion.setKind((String) item.get("kind"));
                suggestion.setDetail((String) item.get("detail"));
                suggestion.setDocumentation((String) item.get("documentation"));
                suggestions.add(suggestion);
            }
            return suggestions;
        } catch (Exception e) {
            log.warn("解析AI补全结果失败: {}", e.getMessage());
            return Collections.emptyList();
        }
    }
    
    private CompletionSuggestion createSuggestion(String label, String insertText, String kind, String detail, String documentation) {
        CompletionSuggestion suggestion = new CompletionSuggestion();
        suggestion.setLabel(label);
        suggestion.setInsertText(StringUtils.defaultIfBlank(insertText, label));
        suggestion.setKind(kind);
        suggestion.setDetail(detail);
        suggestion.setDocumentation(documentation);
        return suggestion;
    }
    
    private List<CompletionSuggestion> deduplicateSuggestions(List<CompletionSuggestion> suggestions) {
        return suggestions.stream()
                .filter(s -> StringUtils.isNotBlank(s.getLabel()) && StringUtils.isNotBlank(s.getInsertText()))
                .collect(Collectors.collectingAndThen(
                        Collectors.toMap(
                                s -> s.getLabel() + "::" + s.getInsertText(),
                                s -> s,
                                (a, b) -> a,
                                LinkedHashMap::new
                        ),
                        map -> map.values().stream().limit(30).collect(Collectors.toList())
                ));
    }
    
    private LLMProvider getLLMProvider() {
        return llmProviders.stream()
                .filter(provider -> provider.getName().equalsIgnoreCase(defaultProvider))
                .filter(LLMProvider::isAvailable)
                .findFirst()
                .orElse(null);
    }
}


