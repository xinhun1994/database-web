package com.database.service.ai.impl;

import com.database.dto.ai.*;
import com.database.enums.DatabaseType;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.ai.LLMProvider;
import com.database.service.ai.LLMProviderResolver;
import com.database.service.ai.SchemaService;
import com.database.service.ai.SQLOptimizationService;
import com.database.service.ai.AIResponseCacheService;
import com.database.util.ConnectionManager;
import com.database.util.ExecutionPlanUtil;
import com.database.exception.AiServiceException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.util.*;

/**
 * SQL优化服务实现
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SQLOptimizationServiceImpl implements SQLOptimizationService {
    
    private final LLMProviderResolver llmProviderResolver;
    private final SchemaService schemaService;
    private final ConnectionManager connectionManager;
    private final ConnectionConfigRepository connectionConfigRepository;
    private final ExecutionPlanUtil executionPlanUtil;
    private final AIResponseCacheService aiResponseCacheService;
    
    @Override
    public SQLOptimizationResponse optimizeSQL(SQLOptimizationRequest request) {
        String sql = request.getSql();
        if (sql == null || sql.trim().isEmpty()) {
            throw AiServiceException.badRequest("SQL语句不能为空");
        }

        Optional<SQLOptimizationResponse> cached = aiResponseCacheService.get(
                "SQL_OPTIMIZATION", request, SQLOptimizationResponse.class);
        if (cached.isPresent()) {
            return cached.get();
        }
        
        // 获取连接配置
        ConnectionConfig config = connectionConfigRepository.findById(request.getConnectionId())
                .orElseThrow(() -> AiServiceException.notFound("连接配置不存在"));
        
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        
        // 如果数据库类型是Redis，不支持执行计划
        if (dbType == DatabaseType.REDIS) {
            throw AiServiceException.badRequest("Redis数据库不支持SQL优化分析");
        }
        
        SQLOptimizationResponse response = new SQLOptimizationResponse();
        response.setOriginalSql(sql);
        
        List<OptimizationSuggestion> suggestions = new ArrayList<>();
        
        // 1. 基于规则的优化建议
        suggestions.addAll(analyzeByRules(sql, dbType));
        
        // 2. 执行计划分析（如果启用）
        String executionPlan = null;
        if (Boolean.TRUE.equals(request.getIncludeExecutionPlan())) {
            try {
                Connection conn = connectionManager.getConnection(
                    request.getConnectionId(),
                    convertToDTO(config),
                    dbType
                );
                executionPlan = executionPlanUtil.getExecutionPlan(conn, dbType, sql);
                response.setExecutionPlanAnalysis(executionPlan);
                
                // 基于执行计划的AI分析
                suggestions.addAll(analyzeByAI(sql, executionPlan, request.getConnectionId(), dbType));
            } catch (Exception e) {
                log.warn("获取执行计划失败，跳过执行计划分析: " + e.getMessage());
            }
        } else {
            // 即使不获取执行计划，也可以基于SQL本身进行AI分析
            suggestions.addAll(analyzeByAI(sql, null, request.getConnectionId(), dbType));
        }
        
        response.setOptimizationSuggestions(suggestions);
        
        // 3. 性能评估
        SQLOptimizationResponse.EstimatedPerformance performance = evaluatePerformance(suggestions);
        response.setEstimatedPerformance(performance);
        
        // 4. 生成优化后的SQL（基于所有建议，让AI生成最终优化版本）
        // @AI-Begin vQ8k2 20260428 Qoder
        String optimizedSql = generateOptimizedSqlByAI(sql, suggestions, request.getConnectionId(), dbType);
        if (optimizedSql == null || optimizedSql.trim().isEmpty()) {
            // 降级：尝试从建议中提取
            optimizedSql = extractOptimizedSqlFromSuggestions(suggestions);
        }
        if (optimizedSql != null && !optimizedSql.trim().isEmpty()) {
            response.setOptimizedSql(optimizedSql);
        }
        // @AI-End vQ8k2 20260428 Qoder
        
        aiResponseCacheService.put("SQL_OPTIMIZATION", request, response);
        return response;
    }
    
    /**
     * 基于规则的优化建议
     */
    private List<OptimizationSuggestion> analyzeByRules(String sql, DatabaseType dbType) {
        List<OptimizationSuggestion> suggestions = new ArrayList<>();
        String sqlLower = sql.toLowerCase();
        
        // 检查LIKE查询使用前导通配符
        if (sqlLower.contains("like '%") || sqlLower.contains("like \"%")) {
            OptimizationSuggestion suggestion = new OptimizationSuggestion();
            suggestion.setType("PERFORMANCE");
            suggestion.setSeverity("HIGH");
            suggestion.setTitle("LIKE查询使用前导通配符");
            suggestion.setDescription("使用 '%xxx%' 会导致全表扫描，无法使用索引，性能较差");
            suggestion.setLocation("WHERE子句");
            suggestion.setImpact("可能提升查询性能10-100倍");
            suggestions.add(suggestion);
        }
        
        // 检查SELECT *
        if (sqlLower.matches("select\\s+\\*")) {
            OptimizationSuggestion suggestion = new OptimizationSuggestion();
            suggestion.setType("BEST_PRACTICE");
            suggestion.setSeverity("MEDIUM");
            suggestion.setTitle("使用SELECT *");
            suggestion.setDescription("SELECT * 会返回所有列，包括不需要的列，增加网络传输和内存消耗");
            suggestion.setLocation("SELECT子句");
            suggestion.setImpact("减少数据传输量，提升查询性能");
            suggestions.add(suggestion);
        }
        
        // 检查缺少WHERE条件
        if (sqlLower.contains("delete from") || sqlLower.contains("update ")) {
            if (!sqlLower.contains("where")) {
                OptimizationSuggestion suggestion = new OptimizationSuggestion();
                suggestion.setType("SECURITY");
                suggestion.setSeverity("HIGH");
                suggestion.setTitle("缺少WHERE条件");
                suggestion.setDescription("DELETE或UPDATE语句缺少WHERE条件，可能导致误删或误更新所有数据");
                suggestion.setLocation("DELETE/UPDATE语句");
                suggestion.setImpact("防止数据丢失");
                suggestions.add(suggestion);
            }
        }
        
        // 检查ORDER BY没有LIMIT
        if (sqlLower.contains("order by") && !sqlLower.contains("limit") && !sqlLower.contains("top") && !sqlLower.contains("rownum")) {
            OptimizationSuggestion suggestion = new OptimizationSuggestion();
            suggestion.setType("PERFORMANCE");
            suggestion.setSeverity("MEDIUM");
            suggestion.setTitle("ORDER BY没有限制结果集");
            suggestion.setDescription("ORDER BY需要对所有结果进行排序，如果结果集很大，会消耗大量资源");
            suggestion.setLocation("ORDER BY子句");
            suggestion.setImpact("减少排序开销，提升查询性能");
            suggestions.add(suggestion);
        }
        
        return suggestions;
    }
    
    /**
     * 基于AI的优化建议
     */
    private List<OptimizationSuggestion> analyzeByAI(String sql, String executionPlan, Long connectionId, DatabaseType dbType) {
        try {
            LLMProvider provider = llmProviderResolver.getAvailableProvider();
            if (provider == null || !provider.isAvailable()) {
                log.warn("LLM Provider不可用，跳过AI分析");
                return Collections.emptyList();
            }
            
            // 构建提示词
            StringBuilder prompt = new StringBuilder();
            prompt.append("你是一个专业的数据库优化专家。请分析以下SQL语句，并提供优化建议。\n\n");
            prompt.append("数据库类型: ").append(dbType.getCode()).append("\n\n");
            prompt.append("SQL语句:\n").append(sql).append("\n\n");
            
            if (executionPlan != null && !executionPlan.isEmpty()) {
                prompt.append("执行计划:\n").append(executionPlan).append("\n\n");
            }
            
            // 获取Schema信息（如果有）
            try {
                String schemaPrompt = schemaService.getSchemaPrompt(connectionId);
                if (schemaPrompt != null && !schemaPrompt.isEmpty()) {
                    prompt.append("数据库Schema信息:\n").append(schemaPrompt).append("\n\n");
                }
            } catch (Exception e) {
                log.debug("获取Schema信息失败，跳过: " + e.getMessage());
            }
            
            prompt.append("请提供以下格式的优化建议（JSON格式）:\n");
            prompt.append("[\n");
            prompt.append("  {\n");
            prompt.append("    \"type\": \"PERFORMANCE|INDEX|SECURITY|BEST_PRACTICE\",\n");
            prompt.append("    \"severity\": \"HIGH|MEDIUM|LOW\",\n");
            prompt.append("    \"title\": \"建议标题\",\n");
            prompt.append("    \"description\": \"详细描述\",\n");
            prompt.append("    \"suggestedSql\": \"优化后的SQL（可选）\",\n");
            prompt.append("    \"suggestedIndex\": \"建议的索引（可选）\",\n");
            prompt.append("    \"impact\": \"影响说明\",\n");
            prompt.append("    \"location\": \"问题位置\"\n");
            prompt.append("  }\n");
            prompt.append("]\n");
            prompt.append("\n请只返回JSON数组，不要包含其他文本。");
            
            // 调用LLM
            LLMRequest llmRequest = new LLMRequest();
            llmRequest.setMessages(Arrays.asList(
                new Message("system", "你是一个专业的数据库优化专家，擅长分析SQL性能问题并提供优化建议。"),
                new Message("user", prompt.toString())
            ));
            
            LLMResponse llmResponse = provider.chat(llmRequest);
            String content = llmResponse.getContent();
            
            // 解析JSON响应
            return parseAISuggestions(content);
            
        } catch (Exception e) {
            log.error("AI分析失败", e);
            return Collections.emptyList();
        }
    }
    
    /**
     * 解析AI返回的建议
     */
    private List<OptimizationSuggestion> parseAISuggestions(String content) {
        List<OptimizationSuggestion> suggestions = new ArrayList<>();
        
        try {
            // 尝试提取JSON部分
            String jsonContent = content.trim();
            if (jsonContent.startsWith("```json")) {
                jsonContent = jsonContent.substring(7);
            }
            if (jsonContent.startsWith("```")) {
                jsonContent = jsonContent.substring(3);
            }
            if (jsonContent.endsWith("```")) {
                jsonContent = jsonContent.substring(0, jsonContent.length() - 3);
            }
            jsonContent = jsonContent.trim();
            
            // 使用Jackson解析JSON
            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> suggestionList = (List<Map<String, Object>>) mapper.readValue(jsonContent, List.class);
            
            for (Map<String, Object> item : suggestionList) {
                OptimizationSuggestion suggestion = new OptimizationSuggestion();
                suggestion.setType((String) item.get("type"));
                suggestion.setSeverity((String) item.get("severity"));
                suggestion.setTitle((String) item.get("title"));
                suggestion.setDescription((String) item.get("description"));
                suggestion.setSuggestedSql((String) item.get("suggestedSql"));
                suggestion.setSuggestedIndex((String) item.get("suggestedIndex"));
                suggestion.setImpact((String) item.get("impact"));
                suggestion.setLocation((String) item.get("location"));
                suggestions.add(suggestion);
            }
        } catch (Exception e) {
            log.warn("解析AI建议失败: " + e.getMessage());
        }
        
        return suggestions;
    }
    
    /**
     * 性能评估
     */
    private SQLOptimizationResponse.EstimatedPerformance evaluatePerformance(List<OptimizationSuggestion> suggestions) {
        SQLOptimizationResponse.EstimatedPerformance performance = new SQLOptimizationResponse.EstimatedPerformance();
        
        long highSeverityCount = suggestions.stream()
            .filter(s -> "HIGH".equals(s.getSeverity()))
            .count();
        long mediumSeverityCount = suggestions.stream()
            .filter(s -> "MEDIUM".equals(s.getSeverity()))
            .count();
        
        if (highSeverityCount > 0) {
            performance.setCurrentCost("高");
            performance.setOptimizedCost("低");
            performance.setImprovement("显著提升");
        } else if (mediumSeverityCount > 0) {
            performance.setCurrentCost("中");
            performance.setOptimizedCost("低");
            performance.setImprovement("中等提升");
        } else {
            performance.setCurrentCost("低");
            performance.setOptimizedCost("低");
            performance.setImprovement("无明显问题");
        }
        
        return performance;
    }
    
    // @AI-Begin pR3mN 20260428 Qoder
    /**
     * 通过AI生成综合优化后的SQL
     */
    private String generateOptimizedSqlByAI(String originalSql, List<OptimizationSuggestion> suggestions, Long connectionId, DatabaseType dbType) {
        // 如果没有优化建议，无需生成
        if (suggestions == null || suggestions.isEmpty()) {
            return null;
        }

        try {
            LLMProvider provider = llmProviderResolver.getAvailableProvider();
            if (provider == null || !provider.isAvailable()) {
                log.warn("LLM Provider不可用，跳过AI生成优化SQL");
                return null;
            }

            // 构建优化建议摘要
            StringBuilder suggestionsSummary = new StringBuilder();
            for (int i = 0; i < suggestions.size(); i++) {
                OptimizationSuggestion s = suggestions.get(i);
                suggestionsSummary.append(i + 1).append(". [").append(s.getSeverity()).append("] ").append(s.getTitle());
                if (s.getDescription() != null) {
                    suggestionsSummary.append(" - ").append(s.getDescription());
                }
                suggestionsSummary.append("\n");
                if (s.getSuggestedSql() != null && !s.getSuggestedSql().trim().isEmpty()) {
                    suggestionsSummary.append("   建议SQL: ").append(s.getSuggestedSql()).append("\n");
                }
                if (s.getSuggestedIndex() != null && !s.getSuggestedIndex().trim().isEmpty()) {
                    suggestionsSummary.append("   建议索引: ").append(s.getSuggestedIndex()).append("\n");
                }
            }

            // 获取Schema信息
            String schemaPrompt = "";
            try {
                String sp = schemaService.getSchemaPrompt(connectionId);
                if (sp != null && !sp.isEmpty()) {
                    schemaPrompt = "\n数据库Schema信息:\n" + sp + "\n";
                }
            } catch (Exception e) {
                log.debug("获取Schema信息失败，跳过: " + e.getMessage());
            }

            // 构建提示词
            StringBuilder prompt = new StringBuilder();
            prompt.append("你是一个专业的数据库优化专家。请根据以下优化建议，对原始SQL进行综合优化，输出最终的优化SQL。\n\n");
            prompt.append("数据库类型: ").append(dbType.getCode()).append("\n\n");
            prompt.append("原始SQL:\n").append(originalSql).append("\n\n");
            prompt.append(schemaPrompt);
            prompt.append("优化建议:\n").append(suggestionsSummary).append("\n");
            prompt.append("要求:\n");
            prompt.append("1. 综合应用所有适用的优化建议，生成一份最终的优化SQL\n");
            prompt.append("2. 只输出优化后的SQL语句，不要输出任何解释或说明\n");
            prompt.append("3. 不要使用markdown代码块格式，直接输出纯SQL\n");
            prompt.append("4. 如果某些建议互相冲突，优先应用高严重级别的建议\n");
            prompt.append("5. 确保优化后的SQL语法正确且可执行\n");

            LLMRequest llmRequest = new LLMRequest();
            llmRequest.setMessages(Arrays.asList(
                new Message("system", "你是一个专业的数据库优化专家，擅长根据优化建议生成最终优化SQL。只输出纯SQL，不要任何解释。"),
                new Message("user", prompt.toString())
            ));

            LLMResponse llmResponse = provider.chat(llmRequest);
            String content = llmResponse.getContent();

            if (content != null) {
                // 清理AI可能返回的markdown代码块
                String cleaned = content.trim();
                if (cleaned.startsWith("```sql")) {
                    cleaned = cleaned.substring(6);
                } else if (cleaned.startsWith("```")) {
                    cleaned = cleaned.substring(3);
                }
                if (cleaned.endsWith("```")) {
                    cleaned = cleaned.substring(0, cleaned.length() - 3);
                }
                return cleaned.trim();
            }
            return null;
        } catch (Exception e) {
            log.error("AI生成优化SQL失败", e);
            return null;
        }
    }

    /**
     * 从建议中提取优化SQL（降级方案）
     */
    private String extractOptimizedSqlFromSuggestions(List<OptimizationSuggestion> suggestions) {
        return suggestions.stream()
            .filter(s -> s.getSuggestedSql() != null && !s.getSuggestedSql().trim().isEmpty())
            .map(OptimizationSuggestion::getSuggestedSql)
            .findFirst()
            .orElse(null);
    }
    // @AI-End pR3mN 20260428 Qoder
    
    /**
     * 转换ConnectionConfig为DTO
     */
    private com.database.dto.ConnectionDTO convertToDTO(ConnectionConfig config) {
        com.database.dto.ConnectionDTO dto = new com.database.dto.ConnectionDTO();
        dto.setHost(config.getHost());
        dto.setPort(config.getPort());
        dto.setDatabase(config.getDatabase());
        dto.setUsername(config.getUsername());
        dto.setPassword(config.getPassword());
        dto.setAutoCommit(config.getAutoCommit());
        // @AI-Begin Qd6Yw 20261009 Claude Code
        // 该 DTO 用于建立物理连接：必须带上 Oracle 连接方式与登录身份，
        // 否则 SERVICE_NAME 会被兜底成 SID，SYSDBA/SYSOPER 会退化为普通登录。
        dto.setConnectType(config.getConnectType());
        dto.setOracleLoginRole(config.getOracleLoginRole());
        // @AI-End Qd6Yw 20261009 Claude Code
        return dto;
    }
}

