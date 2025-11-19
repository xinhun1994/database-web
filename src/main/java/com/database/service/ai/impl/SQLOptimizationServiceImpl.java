package com.database.service.ai.impl;

import com.database.dto.ai.*;
import com.database.enums.DatabaseType;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.ai.LLMProvider;
import com.database.service.ai.SchemaService;
import com.database.service.ai.SQLOptimizationService;
import com.database.util.ConnectionManager;
import com.database.util.ExecutionPlanUtil;
import com.database.exception.AiServiceException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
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
    
    private final List<LLMProvider> llmProviders;
    private final SchemaService schemaService;
    private final ConnectionManager connectionManager;
    private final ConnectionConfigRepository connectionConfigRepository;
    private final ExecutionPlanUtil executionPlanUtil;
    
    @Value("${ai.default-provider:doubao}")
    private String defaultProvider;
    
    @Override
    public SQLOptimizationResponse optimizeSQL(SQLOptimizationRequest request) {
        String sql = request.getSql();
        if (sql == null || sql.trim().isEmpty()) {
            throw AiServiceException.badRequest("SQL语句不能为空");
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
        
        // 4. 生成优化后的SQL（如果有建议）
        String optimizedSql = generateOptimizedSql(sql, suggestions);
        if (optimizedSql != null) {
            response.setOptimizedSql(optimizedSql);
        }
        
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
            LLMProvider provider = getLLMProvider();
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
    
    /**
     * 生成优化后的SQL
     */
    private String generateOptimizedSql(String originalSql, List<OptimizationSuggestion> suggestions) {
        // 如果有优化建议包含suggestedSql，返回第一个
        return suggestions.stream()
            .filter(s -> s.getSuggestedSql() != null && !s.getSuggestedSql().trim().isEmpty())
            .map(OptimizationSuggestion::getSuggestedSql)
            .findFirst()
            .orElse(null);
    }
    
    /**
     * 获取LLM Provider
     */
    private LLMProvider getLLMProvider() {
        return llmProviders.stream()
            .filter(p -> p.getName().equals(defaultProvider) && p.isAvailable())
            .findFirst()
            .orElse(null);
    }
    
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
        return dto;
    }
}

