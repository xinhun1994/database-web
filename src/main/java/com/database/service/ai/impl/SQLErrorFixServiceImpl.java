package com.database.service.ai.impl;

import com.database.dto.ai.*;
import com.database.enums.DatabaseType;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.ai.LLMProvider;
import com.database.service.ai.SchemaService;
import com.database.service.ai.SQLErrorFixService;
import com.database.exception.AiServiceException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * SQL错误分析与修复服务实现
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SQLErrorFixServiceImpl implements SQLErrorFixService {

    private final List<LLMProvider> llmProviders;
    private final SchemaService schemaService;
    private final ConnectionConfigRepository connectionConfigRepository;

    @Value("${ai.default-provider:doubao}")
    private String defaultProvider;

    @Override
    public SQLErrorFixResponse analyzeAndFix(SQLErrorFixRequest request) {
        String sql = request.getSql();
        String errorMessage = request.getErrorMessage();

        if (sql == null || sql.trim().isEmpty()) {
            throw AiServiceException.badRequest("SQL语句不能为空");
        }
        if (errorMessage == null || errorMessage.trim().isEmpty()) {
            throw AiServiceException.badRequest("错误信息不能为空");
        }

        // 获取连接配置
        ConnectionConfig config = connectionConfigRepository.findById(request.getConnectionId())
                .orElseThrow(() -> AiServiceException.notFound("连接配置不存在"));

        DatabaseType dbType = DatabaseType.fromCode(config.getDatabaseType());

        // Redis不支持SQL分析
        if (dbType == DatabaseType.REDIS) {
            throw AiServiceException.badRequest("Redis数据库不支持SQL错误分析");
        }

        SQLErrorFixResponse response = new SQLErrorFixResponse();

        // 1. 基于规则的快速分析
        Map<String, String> quickFix = analyzeByRules(sql, errorMessage, dbType);
        if (quickFix != null) {
            response.setErrorAnalysis(quickFix.get("analysis"));
            response.setFixSuggestion(quickFix.get("suggestion"));
            response.setFixSteps(parseFixSteps(quickFix.get("steps")));
            response.setFixedSql(quickFix.get("fixedSql"));
            response.setPreventionAdvice(quickFix.get("prevention"));
            return response;
        }

        // 2. AI深度分析
        try {
            return analyzeByAI(sql, errorMessage, request.getConnectionId(), dbType);
        } catch (Exception e) {
            log.error("AI分析SQL错误失败", e);
            // AI分析失败时返回通用响应
            response.setErrorAnalysis("无法通过AI自动分析该错误，建议手动检查SQL语句语法。");
            response.setFixSuggestion("请仔细检查SQL语法，确保表名、列名、关键字等正确。");
            response.setFixSteps(Arrays.asList(
                    "1. 检查表名和列名是否存在",
                    "2. 检查SQL语法是否正确",
                    "3. 确认数据库类型是否匹配",
                    "4. 查看错误信息的具体位置"
            ));
            return response;
        }
    }

    /**
     * 基于规则的快速分析（常见的SQL错误）
     */
    private Map<String, String> analyzeByRules(String sql, String errorMessage, DatabaseType dbType) {
        String lowerError = errorMessage.toLowerCase();
        String lowerSql = sql.toLowerCase();
        Map<String, String> result = new HashMap<>();

        // ORA-00904: 无效的标识符
        if (lowerError.contains("ora-00904") || lowerError.contains("invalid identifier")) {
            result.put("analysis", "错误原因：SQL语句中使用了无效的列名或表别名。ORA-00904表示指定的列名在当前上下文中不存在。");
            result.put("suggestion", "请检查列名是否正确拼写，确认引用的表是否包含该列。");
            result.put("steps", "1. 检查错误信息中提示的列名|2. 确认该列是否存在于相关表中|3. 检查表别名是否正确定义和使用");
            result.put("fixedSql", "");
            result.put("prevention", "编写SQL前先查看表结构，使用准确的列名。");
            return result;
        }

        // ORA-00942: 表或视图不存在
        if (lowerError.contains("ora-00942") || lowerError.contains("table or view does not exist")) {
            result.put("analysis", "错误原因：引用的表或视图在数据库中不存在。可能是表名拼写错误或未使用正确的schema前缀。");
            result.put("suggestion", "请确认表名是否正确，检查是否需要添加schema前缀（如 schema.table_name）。");
            result.put("steps", "1. 检查表名拼写是否正确|2. 确认表是否在当前用户schema下|3. 如果表在其他schema下，需要添加schema前缀");
            result.put("fixedSql", "");
            result.put("prevention", "在执行SQL前先通过数据库对象浏览器确认表是否存在。");
            return result;
        }

        // ORA-00936: 缺少表达式
        if (lowerError.contains("ora-00936") || lowerError.contains("missing expression")) {
            result.put("analysis", "错误原因：SQL语句中缺少必需的表达式。可能是SELECT列表、VALUES列表或SET子句中缺少值。");
            result.put("suggestion", "请检查INSERT语句的VALUES、SELECT语句的列列表或UPDATE语句的SET子句是否完整。");
            result.put("steps", "1. 检查INSERT语句VALUES后的值是否完整|2. 检查SELECT列表是否有遗漏|3. 检查UPDATE的SET子句格式");
            result.put("fixedSql", "");
            result.put("prevention", "编写SQL时确保每个子句都包含必需的元素。");
            return result;
        }

        // ORA-00917: 缺失逗号
        if (lowerError.contains("ora-00917") || lowerError.contains("missing comma")) {
            result.put("analysis", "错误原因：SQL语句中缺少逗号分隔符。通常出现在列名列表或值列表中。");
            result.put("suggestion", "请检查INSERT语句的列名列表或VALUES列表，确保元素之间用逗号分隔。");
            result.put("steps", "1. 逐个检查INSERT语句中的列名|2. 确认VALUES列表中每个值都用逗号分隔|3. 注意最后一个元素后不需要逗号");
            result.put("fixedSql", "");
            result.put("prevention", "编写INSERT语句时注意格式规范，每行列名和值便于检查。");
            return result;
        }

        // ORA-00001: 唯一约束冲突
        if (lowerError.contains("ora-00001") || lowerError.contains("unique constraint")) {
            result.put("analysis", "错误原因：违反唯一约束，试图插入或更新重复的主键或唯一索引值。");
            result.put("suggestion", "请检查插入的值是否与表中已有数据重复，或修改唯一约束。");
            result.put("steps", "1. 确定是哪个唯一约束冲突|2. 查询表中已有的数据确认重复值|3. 决定是修改插入值还是使用UPDATE|4. 或考虑先删除重复数据再插入");
            result.put("fixedSql", "");
            result.put("prevention", "在插入前先查询确认是否存在重复数据，或使用MERGE语句。");
            return result;
        }

        // ORA-02291: 外键约束违反
        if (lowerError.contains("ora-02291") || lowerError.contains("integrity constraint")) {
            result.put("analysis", "错误原因：违反外键约束，引用了父表中不存在的键值。");
            result.put("suggestion", "请确保INSERT或UPDATE的值在父表的外键列中存在。");
            result.put("steps", "1. 确定是哪个外键约束冲突|2. 查询父表中相关列的值|3. 确保子表的引用值在父表中存在|4. 先插入父表记录再插入子表记录");
            result.put("fixedSql", "");
            result.put("prevention", "插入数据时遵循先父表后子表的顺序。");
            return result;
        }

        // MySQL错误：Unknown column
        if (lowerError.contains("unknown column")) {
            result.put("analysis", "错误原因：SQL语句中引用了不存在的列名。");
            result.put("suggestion", "请检查列名拼写是否正确，确认表结构中是否包含该列。");
            result.put("steps", "1. 检查错误提示中的列名|2. 使用DESC table_name查看表结构|3. 确认列名拼写正确");
            result.put("fixedSql", "");
            result.put("prevention", "使用DESCRIBE或SHOW COLUMNS确认表结构后再编写SQL。");
            return result;
        }

        // MySQL错误：Table doesn't exist
        if (lowerError.contains("table") && lowerError.contains("doesn't exist")) {
            result.put("analysis", "错误原因：引用的表在数据库中不存在。");
            result.put("suggestion", "请确认数据库名称正确，以及表名拼写无误。");
            result.put("steps", "1. 确认数据库是否正确选择|2. 检查表名拼写|3. 确认是否需要使用database.table格式");
            result.put("fixedSql", "");
            result.put("prevention", "使用SHOW TABLES确认表是否存在。");
            return result;
        }

        // 语法错误
        if (lowerError.contains("syntax") || lowerError.contains("语法")) {
            result.put("analysis", "错误原因：SQL语句存在语法错误。");
            result.put("suggestion", "请仔细检查SQL语法，确保关键字、引号、括号等配对正确。");
            result.put("steps", "1. 检查关键字拼写|2. 确认引号（单引号、双引号）是否正确配对|3. 检查括号是否正确闭合|4. 确认每条语句以分号结束");
            result.put("fixedSql", "");
            result.put("prevention", "使用SQL格式化工具整理SQL，便于发现语法问题。");
            return result;
        }

        // 除零错误
        if (lowerError.contains("division") && lowerError.contains("zero")) {
            result.put("analysis", "错误原因：SQL中除法运算的除数为零。");
            result.put("suggestion", "请使用CASE语句处理除数可能为零的情况。");
            result.put("steps", "1. 找出导致除零的字段|2. 使用CASE WHEN divisor != 0 THEN ... END 或 NULLIF函数处理");
            result.put("fixedSql", "SELECT CASE WHEN divisor != 0 THEN numerator / divisor ELSE NULL END AS result FROM table_name");
            result.put("prevention", "做除法运算前使用NULLIF函数或CASE语句检查除数。");
            return result;
        }

        return null; // 未匹配到规则，返回null进行AI分析
    }

    /**
     * AI深度分析
     */
    private SQLErrorFixResponse analyzeByAI(String sql, String errorMessage, Long connectionId, DatabaseType dbType) {
        LLMProvider provider = getLLMProvider();
        if (provider == null || !provider.isAvailable()) {
            throw AiServiceException.providerUnavailable("AI服务当前不可用，请检查配置");
        }

        StringBuilder prompt = new StringBuilder();
        prompt.append("你是一个专业的数据库工程师，擅长分析和修复SQL错误。请分析以下SQL错误并提供修复方案。\n\n");
        prompt.append("数据库类型: ").append(dbType.getCode()).append("\n\n");
        prompt.append("出错的SQL语句:\n").append(sql).append("\n\n");
        prompt.append("错误信息:\n").append(errorMessage).append("\n\n");

        // 获取Schema信息（如果有）
        try {
            String schemaPrompt = schemaService.getSchemaPrompt(connectionId);
            if (schemaPrompt != null && !schemaPrompt.isEmpty()) {
                prompt.append("数据库Schema信息:\n").append(schemaPrompt).append("\n\n");
            }
        } catch (Exception e) {
            log.debug("获取Schema信息失败，跳过: " + e.getMessage());
        }

        prompt.append("请提供以下格式的修复方案（JSON格式）:\n");
        prompt.append("{\n");
        prompt.append("  \"errorAnalysis\": \"错误原因分析\",\n");
        prompt.append("  \"fixSuggestion\": \"修复建议\",\n");
        prompt.append("  \"fixedSql\": \"修复后的SQL语句（如果可以直接修复）\",\n");
        prompt.append("  \"fixSteps\": [\"步骤1\", \"步骤2\", \"步骤3\"],\n");
        prompt.append("  \"relatedObjects\": [\"相关表或列\"],\n");
        prompt.append("  \"preventionAdvice\": \"预防建议\"\n");
        prompt.append("}\n\n");
        prompt.append("请只返回JSON对象，不要包含其他文本。如果无法提供修复后的SQL，将fixedSql设为空字符串。");

        LLMRequest llmRequest = new LLMRequest();
        llmRequest.setMessages(Arrays.asList(
                new Message("system", "你是一个专业的数据库工程师，擅长分析SQL错误原因并提供精确的修复方案。"),
                new Message("user", prompt.toString())
        ));

        LLMResponse llmResponse = provider.chat(llmRequest);
        String content = llmResponse.getContent();

        return parseAIResponse(content);
    }

    /**
     * 解析AI返回的响应
     */
    private SQLErrorFixResponse parseAIResponse(String content) {
        SQLErrorFixResponse response = new SQLErrorFixResponse();

        try {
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

            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            Map<String, Object> parsed = mapper.readValue(jsonContent, Map.class);

            response.setErrorAnalysis((String) parsed.get("errorAnalysis"));
            response.setFixSuggestion((String) parsed.get("fixSuggestion"));
            response.setFixedSql((String) parsed.get("fixedSql"));
            response.setPreventionAdvice((String) parsed.get("preventionAdvice"));

            if (parsed.get("fixSteps") instanceof List) {
                @SuppressWarnings("unchecked")
                List<String> steps = (List<String>) parsed.get("fixSteps");
                response.setFixSteps(steps);
            }

            if (parsed.get("relatedObjects") instanceof List) {
                @SuppressWarnings("unchecked")
                List<String> objects = (List<String>) parsed.get("relatedObjects");
                response.setRelatedObjects(objects);
            }
        } catch (Exception e) {
            log.warn("解析AI响应失败: " + e.getMessage() + "\n原始内容: " + content);
            // 解析失败，返回原始内容作为分析
            response.setErrorAnalysis("AI分析结果解析失败，以下是AI原始回复：\n" + content);
            response.setFixSuggestion("请根据上述分析手动修复SQL。");
        }

        return response;
    }

    /**
     * 解析修复步骤
     */
    private List<String> parseFixSteps(String steps) {
        if (steps == null || steps.isEmpty()) {
            return Collections.emptyList();
        }
        return Arrays.asList(steps.split("\\|"));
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
}
