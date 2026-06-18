package com.database.service.ai.impl;

import com.database.dto.ai.*;
import com.database.config.AIConfig;
import com.database.service.ai.DatabaseInsightsService;
import com.database.service.ai.LLMProvider;
import com.database.service.ai.LLMProviderResolver;
import com.database.service.ai.SchemaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.function.Consumer;

/**
 * 数据库洞察服务实现
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DatabaseInsightsServiceImpl implements DatabaseInsightsService {
    
    private final SchemaService schemaService;
    private final LLMProviderResolver llmProviderResolver;
    private final AIConfig aiConfig;
    
    @Override
    public DatabaseInsightsResponse generateInsights(DatabaseInsightsRequest request) {
        List<Map<String, Object>> tables = schemaService.getTables(request.getConnectionId());
        Map<String, List<Map<String, Object>>> tableColumns = loadTableStructures(request, tables);
        
        DatabaseInsightsResponse response = new DatabaseInsightsResponse();
        
        List<DatabaseInsightsResponse.RelationshipInsight> relationships = detectRelationships(tableColumns);
        List<DatabaseInsightsResponse.PatternInsight> patterns = detectPatterns(tableColumns);
        List<DatabaseInsightsResponse.BusinessRuleInsight> businessRules = inferBusinessRules(tableColumns);
        DatabaseInsightsResponse.DataQualityReport dataQualityReport = evaluateDataQuality(tableColumns);
        List<String> aiInsights = generateAIInsights(request, relationships, patterns, businessRules, dataQualityReport);
        
        response.setRelationships(relationships);
        response.setPatterns(patterns);
        response.setBusinessRules(businessRules);
        response.setDataQuality(dataQualityReport);
        response.setAiInsights(aiInsights);
        return response;
    }
    
    private Map<String, List<Map<String, Object>>> loadTableStructures(DatabaseInsightsRequest request, List<Map<String, Object>> tables) {
        Map<String, List<Map<String, Object>>> tableColumns = new HashMap<>();
        int maxTables = Math.max(1, aiConfig.getInsightsMaxTablesWithoutSelection());
        boolean hasTargetTables = request.getTargetTables() != null && !request.getTargetTables().isEmpty();
        int processed = 0;

        for (Map<String, Object> table : tables) {
            String tableName = (String) table.get("tableName");
            if (StringUtils.isBlank(tableName)) {
                continue;
            }
            if (hasTargetTables && !request.getTargetTables().contains(tableName)) {
                continue;
            }
            if (!hasTargetTables && processed >= maxTables) {
                break;
            }
            try {
                Map<String, Object> structure = schemaService.getTableStructure(request.getConnectionId(), tableName);
                if (structure == null) {
                    continue;
                }
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> columns = (List<Map<String, Object>>) structure.get("columns");
                if (columns != null) {
                    tableColumns.put(tableName, columns);
                    processed++;
                }
            } catch (Exception e) {
                log.warn("获取表结构失败: {}", e.getMessage());
            }
        }
        return tableColumns;
    }
    
    private List<DatabaseInsightsResponse.RelationshipInsight> detectRelationships(Map<String, List<Map<String, Object>>> tableColumns) {
        List<DatabaseInsightsResponse.RelationshipInsight> insights = new ArrayList<>();
        Set<String> tableNames = tableColumns.keySet();
        
        for (Map.Entry<String, List<Map<String, Object>>> entry : tableColumns.entrySet()) {
            String tableName = entry.getKey();
            for (Map<String, Object> column : entry.getValue()) {
                String columnName = (String) column.get("columnName");
                if (StringUtils.isBlank(columnName)) {
                    continue;
                }
                String normalized = columnName.toLowerCase(Locale.ROOT);
                if (!normalized.endsWith("_id")) {
                    continue;
                }
                String targetTable = normalized.substring(0, normalized.length() - 3);
                Optional<String> matchedTable = tableNames.stream()
                        .filter(name -> name.equalsIgnoreCase(targetTable) || name.equalsIgnoreCase(targetTable + "s"))
                        .findFirst();
                if (matchedTable.isPresent()) {
                    DatabaseInsightsResponse.RelationshipInsight insight = new DatabaseInsightsResponse.RelationshipInsight();
                    insight.setFromTable(tableName);
                    insight.setToTable(matchedTable.get());
                    insight.setType("POTENTIAL_FOREIGN_KEY");
                    insight.setDescription(String.format("%s.%s 可能引用 %s.id", tableName, columnName, matchedTable.get()));
                    insight.setConfidence(0.7);
                    insights.add(insight);
                }
            }
        }
        return insights;
    }
    
    private List<DatabaseInsightsResponse.PatternInsight> detectPatterns(Map<String, List<Map<String, Object>>> tableColumns) {
        List<DatabaseInsightsResponse.PatternInsight> patterns = new ArrayList<>();
        for (Map.Entry<String, List<Map<String, Object>>> entry : tableColumns.entrySet()) {
            String tableName = entry.getKey();
            for (Map<String, Object> column : entry.getValue()) {
                String columnName = (String) column.get("columnName");
                String typeName = column.getOrDefault("typeName", "").toString().toUpperCase(Locale.ROOT);
                if (StringUtils.isBlank(columnName)) {
                    continue;
                }
                if (typeName.contains("DATE") || typeName.contains("TIME")) {
                    DatabaseInsightsResponse.PatternInsight insight = new DatabaseInsightsResponse.PatternInsight();
                    insight.setType("TEMPORAL");
                    insight.setTable(tableName);
                    insight.setColumn(columnName);
                    insight.setDescription("包含时间维度字段，可用于趋势或周期分析。");
                    patterns.add(insight);
                }
                if (columnName.toLowerCase(Locale.ROOT).contains("status")
                        || columnName.toLowerCase(Locale.ROOT).contains("type")) {
                    DatabaseInsightsResponse.PatternInsight insight = new DatabaseInsightsResponse.PatternInsight();
                    insight.setType("CATEGORICAL");
                    insight.setTable(tableName);
                    insight.setColumn(columnName);
                    insight.setDescription("状态/类型字段，适合做聚合统计和分布分析。");
                    patterns.add(insight);
                }
                if (columnName.toLowerCase(Locale.ROOT).contains("amount")
                        || columnName.toLowerCase(Locale.ROOT).contains("price")
                        || columnName.toLowerCase(Locale.ROOT).contains("total")) {
                    DatabaseInsightsResponse.PatternInsight insight = new DatabaseInsightsResponse.PatternInsight();
                    insight.setType("METRIC");
                    insight.setTable(tableName);
                    insight.setColumn(columnName);
                    insight.setDescription("金额类字段，建议监控波动区间和异常值。");
                    patterns.add(insight);
                }
            }
        }
        return patterns;
    }
    
    private List<DatabaseInsightsResponse.BusinessRuleInsight> inferBusinessRules(Map<String, List<Map<String, Object>>> tableColumns) {
        List<DatabaseInsightsResponse.BusinessRuleInsight> rules = new ArrayList<>();
        for (Map.Entry<String, List<Map<String, Object>>> entry : tableColumns.entrySet()) {
            String tableName = entry.getKey();
            for (Map<String, Object> column : entry.getValue()) {
                String columnName = (String) column.get("columnName");
                if (StringUtils.isBlank(columnName)) {
                    continue;
                }
                String lower = columnName.toLowerCase(Locale.ROOT);
                if (lower.contains("status")) {
                    DatabaseInsightsResponse.BusinessRuleInsight rule = new DatabaseInsightsResponse.BusinessRuleInsight();
                    rule.setRule("状态字段应使用有限状态集合，并提供状态机转换约束。");
                    rule.setTable(tableName);
                    rule.setColumn(columnName);
                    rule.setConfidence(0.8);
                    rule.setReason("字段名包含status，通常代表有限状态。");
                    rules.add(rule);
                }
                if (lower.contains("amount") || lower.contains("price") || lower.contains("total")) {
                    DatabaseInsightsResponse.BusinessRuleInsight rule = new DatabaseInsightsResponse.BusinessRuleInsight();
                    rule.setRule("金额字段应大于等于0，可增加货币精度校验。");
                    rule.setTable(tableName);
                    rule.setColumn(columnName);
                    rule.setConfidence(0.75);
                    rule.setReason("金额/价格字段应遵循业务约束，避免负值。");
                    rules.add(rule);
                }
                if (lower.endsWith("_id")) {
                    DatabaseInsightsResponse.BusinessRuleInsight rule = new DatabaseInsightsResponse.BusinessRuleInsight();
                    rule.setRule("外键字段应保持非空并建立索引，保障引用完整性。");
                    rule.setTable(tableName);
                    rule.setColumn(columnName);
                    rule.setConfidence(0.7);
                    rule.setReason("外键字段通常用于连接其他表，非空能确保数据一致性。");
                    rules.add(rule);
                }
            }
        }
        return rules;
    }
    
    private DatabaseInsightsResponse.DataQualityReport evaluateDataQuality(Map<String, List<Map<String, Object>>> tableColumns) {
        DatabaseInsightsResponse.DataQualityReport report = new DatabaseInsightsResponse.DataQualityReport();
        List<DatabaseInsightsResponse.DataQualityIssue> issues = new ArrayList<>();
        
        for (Map.Entry<String, List<Map<String, Object>>> entry : tableColumns.entrySet()) {
            String tableName = entry.getKey();
            for (Map<String, Object> column : entry.getValue()) {
                String columnName = (String) column.get("columnName");
                if (StringUtils.isBlank(columnName)) {
                    continue;
                }
                Object nullable = column.get("nullable");
                if (columnName.toLowerCase(Locale.ROOT).endsWith("_id") && nullable instanceof Number) {
                    if (((Number) nullable).intValue() != 0) {
                        DatabaseInsightsResponse.DataQualityIssue issue = new DatabaseInsightsResponse.DataQualityIssue();
                        issue.setTable(tableName);
                        issue.setColumn(columnName);
                        issue.setIssue("外键允许为空，可能导致孤儿数据。");
                        issue.setSeverity("MEDIUM");
                        issues.add(issue);
                    }
                }
                if (columnName.toLowerCase(Locale.ROOT).contains("email")) {
                    DatabaseInsightsResponse.DataQualityIssue issue = new DatabaseInsightsResponse.DataQualityIssue();
                    issue.setTable(tableName);
                    issue.setColumn(columnName);
                    issue.setIssue("邮箱字段建议增加唯一性或格式校验。");
                    issue.setSeverity("LOW");
                    issues.add(issue);
                }
            }
        }
        
        report.setIssues(issues);
        double score = Math.max(0.5, 1.0 - issues.size() * 0.05);
        report.setOverallScore(Math.round(score * 100) / 100.0);
        report.setRecommendations(Arrays.asList(
                "为关键字段添加非空和唯一性约束",
                "对金额和时间字段增加校验规则",
                "定期运行数据一致性检查任务"
        ));
        return report;
    }
    
    private List<String> generateAIInsights(
            DatabaseInsightsRequest request,
            List<DatabaseInsightsResponse.RelationshipInsight> relationships,
            List<DatabaseInsightsResponse.PatternInsight> patterns,
            List<DatabaseInsightsResponse.BusinessRuleInsight> businessRules,
            DatabaseInsightsResponse.DataQualityReport dataQualityReport
    ) {
        try {
            LLMProvider provider = llmProviderResolver.getAvailableProvider();
            if (provider == null) {
                return Collections.emptyList();
            }
            StringBuilder prompt = new StringBuilder();
            prompt.append("请基于以下数据库信息生成3-4条可执行的数据洞察，使用JSON数组返回。\n\n");
            
            prompt.append("关系洞察:\n");
            relationships.stream().limit(5).forEach(rel ->
                    prompt.append("- ").append(rel.getDescription()).append("\n"));
            
            prompt.append("\n模式洞察:\n");
            patterns.stream().limit(5).forEach(pattern ->
                    prompt.append("- ").append(pattern.getTable()).append(".").append(pattern.getColumn())
                            .append(": ").append(pattern.getDescription()).append("\n"));
            
            prompt.append("\n业务规则:\n");
            businessRules.stream().limit(5).forEach(rule ->
                    prompt.append("- ").append(rule.getRule()).append("\n"));
            
            prompt.append("\n数据质量:\n");
            prompt.append("总体评分: ").append(dataQualityReport.getOverallScore()).append("\n");
            dataQualityReport.getIssues().stream().limit(3).forEach(issue ->
                    prompt.append("- ").append(issue.getTable()).append(".").append(issue.getColumn())
                            .append(": ").append(issue.getIssue()).append("\n"));
            
            prompt.append("\n请以JSON数组的形式返回洞察，例如:\n");
            prompt.append("[\"洞察1\", \"洞察2\"]");
            
            LLMRequest llmRequest = new LLMRequest();
            llmRequest.setMessages(Arrays.asList(
                    new Message("system", "你是一名资深数据分析顾问，擅长根据数据库结构给出洞察。"),
                    new Message("user", prompt.toString())
            ));
            
            LLMResponse response = provider.chat(llmRequest);
            return parseInsights(response.getContent());
        } catch (Exception e) {
            log.warn("AI洞察生成失败: {}", e.getMessage());
            return Collections.emptyList();
        }
    }
    
    @SuppressWarnings("unchecked")
    private List<String> parseInsights(String content) {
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
            return mapper.readValue(json, List.class);
        } catch (Exception e) {
            log.warn("解析AI洞察失败: {}", e.getMessage());
            return Collections.emptyList();
        }
    }
    
    @Override
    public void generateInsightsStream(
            DatabaseInsightsRequest request,
            Consumer<String> onProgress,
            Consumer<DatabaseInsightsResponse> onComplete,
            Consumer<Exception> onError) {
        try {
            // 1. 加载表结构
            onProgress.accept("正在加载数据库表结构...");
            List<Map<String, Object>> tables = schemaService.getTables(request.getConnectionId());
            Map<String, List<Map<String, Object>>> tableColumns = loadTableStructures(request, tables);
            onProgress.accept("已加载 " + tableColumns.size() + " 个表的结构");
            
            DatabaseInsightsResponse response = new DatabaseInsightsResponse();
            
            // 2. 检测表关联
            onProgress.accept("正在分析表关联关系...");
            List<DatabaseInsightsResponse.RelationshipInsight> relationships = detectRelationships(tableColumns);
            response.setRelationships(relationships);
            onProgress.accept("发现 " + relationships.size() + " 个潜在关联关系");
            
            // 3. 检测数据模式
            onProgress.accept("正在检测数据模式...");
            List<DatabaseInsightsResponse.PatternInsight> patterns = detectPatterns(tableColumns);
            response.setPatterns(patterns);
            onProgress.accept("识别出 " + patterns.size() + " 个数据模式");
            
            // 4. 推断业务规则
            onProgress.accept("正在推断业务规则...");
            List<DatabaseInsightsResponse.BusinessRuleInsight> businessRules = inferBusinessRules(tableColumns);
            response.setBusinessRules(businessRules);
            onProgress.accept("生成 " + businessRules.size() + " 条业务规则建议");
            
            // 5. 评估数据质量
            onProgress.accept("正在评估数据质量...");
            DatabaseInsightsResponse.DataQualityReport dataQualityReport = evaluateDataQuality(tableColumns);
            response.setDataQuality(dataQualityReport);
            onProgress.accept("数据质量评分: " + dataQualityReport.getOverallScore());
            
            // 6. 生成AI洞察（流式）
            onProgress.accept("正在生成AI洞察...");
            generateAIInsightsStream(request, relationships, patterns, businessRules, dataQualityReport,
                aiInsights -> {
                    response.setAiInsights(aiInsights);
                    onProgress.accept("AI洞察生成完成");
                    onComplete.accept(response);
                },
                onError
            );
            
        } catch (Exception e) {
            log.error("流式生成数据库洞察失败", e);
            onError.accept(e);
        }
    }
    
    private void generateAIInsightsStream(
            DatabaseInsightsRequest request,
            List<DatabaseInsightsResponse.RelationshipInsight> relationships,
            List<DatabaseInsightsResponse.PatternInsight> patterns,
            List<DatabaseInsightsResponse.BusinessRuleInsight> businessRules,
            DatabaseInsightsResponse.DataQualityReport dataQualityReport,
            Consumer<List<String>> onComplete,
            Consumer<Exception> onError) {
        try {
            LLMProvider provider = llmProviderResolver.getAvailableProvider();
            if (provider == null) {
                onComplete.accept(Collections.emptyList());
                return;
            }
            
            StringBuilder prompt = new StringBuilder();
            prompt.append("请基于以下数据库信息生成3-4条可执行的数据洞察，使用JSON数组返回。\n\n");
            
            prompt.append("关系洞察:\n");
            relationships.stream().limit(5).forEach(rel ->
                    prompt.append("- ").append(rel.getDescription()).append("\n"));
            
            prompt.append("\n模式洞察:\n");
            patterns.stream().limit(5).forEach(pattern ->
                    prompt.append("- ").append(pattern.getTable()).append(".").append(pattern.getColumn())
                            .append(": ").append(pattern.getDescription()).append("\n"));
            
            prompt.append("\n业务规则:\n");
            businessRules.stream().limit(5).forEach(rule ->
                    prompt.append("- ").append(rule.getRule()).append("\n"));
            
            prompt.append("\n数据质量:\n");
            prompt.append("总体评分: ").append(dataQualityReport.getOverallScore()).append("\n");
            dataQualityReport.getIssues().stream().limit(3).forEach(issue ->
                    prompt.append("- ").append(issue.getTable()).append(".").append(issue.getColumn())
                            .append(": ").append(issue.getIssue()).append("\n"));
            
            prompt.append("\n请以JSON数组的形式返回洞察，例如:\n");
            prompt.append("[\"洞察1\", \"洞察2\"]");
            
            LLMRequest llmRequest = new LLMRequest();
            llmRequest.setMessages(Arrays.asList(
                    new Message("system", "你是一名资深数据分析顾问，擅长根据数据库结构给出洞察。"),
                    new Message("user", prompt.toString())
            ));
            
            // 使用流式调用LLM
            StringBuilder fullContent = new StringBuilder();
            provider.chatStream(llmRequest,
                // onChunk: 收集内容片段
                chunk -> {
                    fullContent.append(chunk);
                },
                // onComplete: LLM响应完成，解析结果
                llmResponse -> {
                    try {
                        List<String> insights = parseInsights(fullContent.toString());
                        onComplete.accept(insights);
                    } catch (Exception e) {
                        log.warn("解析AI洞察失败: {}", e.getMessage());
                        onComplete.accept(Collections.emptyList());
                    }
                },
                // onError: 错误处理
                onError
            );
        } catch (Exception e) {
            log.warn("AI洞察生成失败: {}", e.getMessage());
            onComplete.accept(Collections.emptyList());
        }
    }
}


