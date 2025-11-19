package com.database.service.ai.impl;

import com.database.dto.ai.*;
import com.database.enums.DatabaseType;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.ai.LLMProvider;
import com.database.service.ai.SQLAuditService;
import com.database.service.ai.SchemaService;
import com.database.exception.AiServiceException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * SQL安全审计服务实现
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SQLAuditServiceImpl implements SQLAuditService {
    
    private static final Pattern SQL_INJECTION_PATTERN = Pattern.compile("(?i)(or|and)\\s+1\\s*=\\s*1|(--|#)|(/\\*)|;\\s*drop");
    private static final Pattern UNION_SELECT_PATTERN = Pattern.compile("(?i)union\\s+select");
    private static final List<String> DANGEROUS_KEYWORDS = Arrays.asList("drop ", "truncate ", "alter ", "grant ", "revoke ");
    private static final List<String> SENSITIVE_COLUMNS = Arrays.asList("password", "passwd", "ssn", "credit", "card", "id_number", "phone", "email");
    
    private final List<LLMProvider> llmProviders;
    private final SchemaService schemaService;
    private final ConnectionConfigRepository connectionConfigRepository;
    
    @Value("${ai.default-provider:doubao}")
    private String defaultProvider;
    
    @Override
    public SQLAuditResponse audit(SQLAuditRequest request) {
        String sql = request.getSql();
        if (StringUtils.isBlank(sql)) {
            throw new IllegalArgumentException("SQL语句不能为空");
        }
        
        ConnectionConfig config = connectionConfigRepository.findById(request.getConnectionId())
                .orElseThrow(() -> AiServiceException.notFound("连接配置不存在"));
        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());
        
        List<SQLAuditIssue> issues = new ArrayList<>();
        issues.addAll(checkInjection(sql));
        issues.addAll(checkDangerousOperations(sql));
        issues.addAll(checkPermissions(sql, request.getUserRole()));
        issues.addAll(checkSensitiveData(sql));
        issues.addAll(checkBestPractices(sql));
        issues.addAll(analyzeWithAI(sql, request, dbType));
        
        SQLAuditResponse response = new SQLAuditResponse();
        response.setIssues(issues);
        
        String riskLevel = calculateRiskLevel(issues);
        response.setRiskLevel(riskLevel);
        response.setAllowed(!"HIGH".equals(riskLevel));
        response.setReason(buildReason(riskLevel, issues));
        response.setRecommendations(buildRecommendations(issues));
        response.setSummary(buildSummary(request, dbType, riskLevel, issues));
        
        return response;
    }
    
    private List<SQLAuditIssue> checkInjection(String sql) {
        List<SQLAuditIssue> issues = new ArrayList<>();
        if (SQL_INJECTION_PATTERN.matcher(sql).find() || UNION_SELECT_PATTERN.matcher(sql).find()) {
            SQLAuditIssue issue = new SQLAuditIssue();
            issue.setType("SQL_INJECTION");
            issue.setSeverity("HIGH");
            issue.setTitle("检测到潜在的SQL注入模式");
            issue.setDescription("SQL包含可疑的字符串（如 OR 1=1、注释符、UNION SELECT 等），可能存在注入风险。");
            issue.setLocation("WHERE子句/整体语句");
            issue.setSuggestion("建议使用参数化查询，并对用户输入进行严格校验。");
            issues.add(issue);
        }
        return issues;
    }
    
    private List<SQLAuditIssue> checkDangerousOperations(String sql) {
        List<SQLAuditIssue> issues = new ArrayList<>();
        String normalized = sql.toLowerCase(Locale.ROOT);
        for (String keyword : DANGEROUS_KEYWORDS) {
            if (normalized.contains(keyword)) {
                SQLAuditIssue issue = new SQLAuditIssue();
                issue.setType("DANGEROUS_OPERATION");
                issue.setSeverity("HIGH");
                issue.setTitle("检测到高危操作: " + keyword.trim().toUpperCase());
                issue.setDescription("SQL包含" + keyword.trim().toUpperCase() + " 操作，可能导致结构或数据被破坏。");
                issue.setLocation("语句主体");
                issue.setSuggestion("请确认该操作是否必要，执行前需做好备份并进行权限校验。");
                issues.add(issue);
            }
        }
        if ((normalized.startsWith("delete") || normalized.startsWith("update")) && !normalized.contains(" where ")) {
            SQLAuditIssue issue = new SQLAuditIssue();
            issue.setType("DANGEROUS_OPERATION");
            issue.setSeverity("HIGH");
            issue.setTitle("DELETE/UPDATE 缺少 WHERE 条件");
            issue.setDescription("未检测到 WHERE 条件，可能导致整表数据被修改。");
            issue.setLocation("语句主体");
            issue.setSuggestion("请添加明确的 WHERE 条件，避免全表操作。");
            issues.add(issue);
        }
        return issues;
    }
    
    private List<SQLAuditIssue> checkPermissions(String sql, String userRole) {
        if (userRole == null) {
            return Collections.emptyList();
        }
        String normalized = sql.trim().toUpperCase(Locale.ROOT);
        boolean isWriteOperation = normalized.startsWith("INSERT")
                || normalized.startsWith("UPDATE")
                || normalized.startsWith("DELETE")
                || normalized.startsWith("CREATE")
                || normalized.startsWith("ALTER")
                || normalized.startsWith("DROP")
                || normalized.startsWith("TRUNCATE");
        
        if ("QUERY".equalsIgnoreCase(userRole) && isWriteOperation) {
            SQLAuditIssue issue = new SQLAuditIssue();
            issue.setType("PRIVILEGE");
            issue.setSeverity("HIGH");
            issue.setTitle("权限不足的写入操作");
            issue.setDescription("当前用户角色为 QUERY，仅允许只读操作。检测到写入/DDL语句，存在越权风险。");
            issue.setLocation("语句主体");
            issue.setSuggestion("请使用具备写权限的账户执行，或更改语句为只读操作。");
            return Collections.singletonList(issue);
        }
        return Collections.emptyList();
    }
    
    private List<SQLAuditIssue> checkSensitiveData(String sql) {
        String normalized = sql.toLowerCase(Locale.ROOT);
        List<SQLAuditIssue> issues = new ArrayList<>();
        for (String column : SENSITIVE_COLUMNS) {
            if (normalized.contains(column)) {
                SQLAuditIssue issue = new SQLAuditIssue();
                issue.setType("DATA_LEAKAGE");
                issue.setSeverity("MEDIUM");
                issue.setTitle("访问潜在敏感字段: " + column);
                issue.setDescription("检测到查询涉及敏感字段 \"" + column + "\"，请确认是否符合最小权限原则。");
                issue.setLocation("SELECT子句");
                issue.setSuggestion("对敏感字段进行脱敏或限制访问，必要时增加审计。");
                issues.add(issue);
            }
        }
        return issues;
    }
    
    private List<SQLAuditIssue> checkBestPractices(String sql) {
        List<SQLAuditIssue> issues = new ArrayList<>();
        String normalized = sql.trim().toUpperCase(Locale.ROOT);
        if (normalized.startsWith("SELECT *")) {
            SQLAuditIssue issue = new SQLAuditIssue();
            issue.setType("BEST_PRACTICE");
            issue.setSeverity("LOW");
            issue.setTitle("使用 SELECT *");
            issue.setDescription("SELECT * 可能返回不必要的数据，增加敏感信息泄露和性能风险。");
            issue.setLocation("SELECT子句");
            issue.setSuggestion("明确列出需要返回的字段，避免冗余数据。");
            issues.add(issue);
        }
        return issues;
    }
    
    private List<SQLAuditIssue> analyzeWithAI(String sql, SQLAuditRequest request, DatabaseType dbType) {
        try {
            LLMProvider provider = getLLMProvider();
            if (provider == null) {
                log.warn("未找到可用的LLM Provider，跳过AI审计");
                return Collections.emptyList();
            }
            
            StringBuilder prompt = new StringBuilder();
            prompt.append("你是一名数据库安全审计专家，请审计以下SQL语句的安全风险。\n");
            prompt.append("数据库类型: ").append(dbType.getCode()).append("\n");
            if (request.getUserRole() != null) {
                prompt.append("执行用户角色: ").append(request.getUserRole()).append("\n");
            }
            prompt.append("\nSQL语句:\n").append(sql).append("\n\n");
            
            try {
                String schemaPrompt = schemaService.getSchemaPrompt(request.getConnectionId());
                prompt.append("数据库Schema信息:\n").append(schemaPrompt).append("\n\n");
            } catch (Exception e) {
                log.debug("获取Schema信息失败，忽略: {}", e.getMessage());
            }
            
            prompt.append("请以JSON数组返回审计问题，格式如下：\n");
            prompt.append("[\n");
            prompt.append("  {\n");
            prompt.append("    \"type\": \"SQL_INJECTION|PRIVILEGE|DANGEROUS_OPERATION|DATA_LEAKAGE|BEST_PRACTICE\",\n");
            prompt.append("    \"severity\": \"HIGH|MEDIUM|LOW\",\n");
            prompt.append("    \"title\": \"问题标题\",\n");
            prompt.append("    \"description\": \"详细描述\",\n");
            prompt.append("    \"location\": \"问题位置\",\n");
            prompt.append("    \"suggestion\": \"整改建议\"\n");
            prompt.append("  }\n");
            prompt.append("]\n");
            prompt.append("仅返回JSON数组。");
            
            LLMRequest llmRequest = new LLMRequest();
            llmRequest.setMessages(Arrays.asList(
                    new Message("system", "你是一名数据库安全审计专家，擅长识别SQL风险并提供建议。"),
                    new Message("user", prompt.toString())
            ));
            
            LLMResponse llmResponse = provider.chat(llmRequest);
            return parseIssues(llmResponse.getContent());
        } catch (Exception e) {
            log.warn("AI审计失败: {}", e.getMessage());
            return Collections.emptyList();
        }
    }
    
    @SuppressWarnings("unchecked")
    private List<SQLAuditIssue> parseIssues(String content) {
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
            List<SQLAuditIssue> issues = new ArrayList<>();
            for (Map<String, Object> item : items) {
                SQLAuditIssue issue = new SQLAuditIssue();
                issue.setType((String) item.getOrDefault("type", "OTHER"));
                issue.setSeverity((String) item.getOrDefault("severity", "MEDIUM"));
                issue.setTitle((String) item.get("title"));
                issue.setDescription((String) item.get("description"));
                issue.setLocation((String) item.get("location"));
                issue.setSuggestion((String) item.get("suggestion"));
                issue.setReference((String) item.get("reference"));
                issues.add(issue);
            }
            return issues;
        } catch (Exception e) {
            log.warn("解析AI审计结果失败: {}", e.getMessage());
            return Collections.emptyList();
        }
    }
    
    private String calculateRiskLevel(List<SQLAuditIssue> issues) {
        boolean hasHigh = issues.stream().anyMatch(i -> "HIGH".equalsIgnoreCase(i.getSeverity()));
        if (hasHigh) {
            return "HIGH";
        }
        boolean hasMedium = issues.stream().anyMatch(i -> "MEDIUM".equalsIgnoreCase(i.getSeverity()));
        if (hasMedium) {
            return "MEDIUM";
        }
        return issues.isEmpty() ? "LOW" : "LOW";
    }
    
    private String buildReason(String riskLevel, List<SQLAuditIssue> issues) {
        if (issues.isEmpty()) {
            return "未发现明显风险，可以安全执行。";
        }
        long highCount = issues.stream().filter(i -> "HIGH".equalsIgnoreCase(i.getSeverity())).count();
        long mediumCount = issues.stream().filter(i -> "MEDIUM".equalsIgnoreCase(i.getSeverity())).count();
        return String.format("检测到 %d 个高风险、%d 个中风险问题。", highCount, mediumCount);
    }
    
    private List<String> buildRecommendations(List<SQLAuditIssue> issues) {
        return issues.stream()
                .map(SQLAuditIssue::getSuggestion)
                .filter(StringUtils::isNotBlank)
                .distinct()
                .collect(Collectors.toList());
    }
    
    private String buildSummary(SQLAuditRequest request, DatabaseType dbType, String riskLevel, List<SQLAuditIssue> issues) {
        return String.format(
                "连接[%s]的SQL审计完成，风险等级：%s，共发现%d个问题。",
                dbType.getCode(),
                riskLevel,
                issues.size()
        );
    }
    
    private LLMProvider getLLMProvider() {
        return llmProviders.stream()
                .filter(provider -> provider.getName().equalsIgnoreCase(defaultProvider))
                .filter(LLMProvider::isAvailable)
                .findFirst()
                .orElse(null);
    }
}


