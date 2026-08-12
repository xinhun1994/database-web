package com.database.service.ai.impl;

import com.database.dto.ai.*;
import com.database.enums.DatabaseType;
import com.database.model.ConnectionConfig;
import com.database.repository.ConnectionConfigRepository;
import com.database.service.ai.LLMProvider;
import com.database.service.ai.LLMProviderResolver;
import com.database.service.ai.SchemaService;
import com.database.service.ai.SQLErrorFixService;
import com.database.exception.AiServiceException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * SQL错误分析与修复服务实现
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SQLErrorFixServiceImpl implements SQLErrorFixService {

    private final LLMProviderResolver llmProviderResolver;
    private final SchemaService schemaService;
    private final ConnectionConfigRepository connectionConfigRepository;

    // @AI-Begin Mx7Rn 20260721 Claude
    /** 多轮自动对话最大轮数，防止无限循环 */
    private static final int MAX_ROUNDS = 8;
    // @AI-End Mx7Rn 20260721 Claude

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

        // @AI-Begin Aa9Kp 20260721 Claude
        // 始终调用大模型进行多轮自动对话分析；规则匹配结论作为线索注入第一轮prompt
        return analyzeByAIMultiTurn(sql, errorMessage, request.getConnectionId(), dbType);
        // @AI-End Aa9Kp 20260721 Claude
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

        return null; // 未匹配到规则，返回null
    }

    // @AI-Begin Bb3Lm 20260721 Claude
    /**
     * 大模型多轮自动对话分析：连续对话直到 needContinue=false 或达到最大轮数，
     * 返回最终结论与完整思考链路。规则匹配结论作为线索注入第一轮。
     */
    private SQLErrorFixResponse analyzeByAIMultiTurn(String sql, String errorMessage, Long connectionId, DatabaseType dbType) {
        LLMProvider provider = llmProviderResolver.getAvailableProvider();
        if (provider == null || !provider.isAvailable()) {
            throw AiServiceException.providerUnavailable("AI服务当前不可用，请检查配置");
        }

        String ruleHint = buildRuleHint(sql, errorMessage, dbType);
        String schemaPrompt = safeGetSchemaPrompt(connectionId);

        List<Message> messages = new ArrayList<>();
        messages.add(new Message("system",
                "你是一个专业的数据库工程师，擅长分析SQL错误原因并提供精确的修复方案。你可以通过多轮思考逐步深入分析，直到给出最终修复结论。"));
        messages.add(new Message("user", buildFirstUserPrompt(sql, errorMessage, dbType, schemaPrompt, ruleHint)));

        List<RoundThought> thoughtProcess = new ArrayList<>();
        Map<String, Object> lastParsed = null;
        String lastRawContent = null;

        try {
            for (int round = 1; round <= MAX_ROUNDS; round++) {
                LLMRequest llmRequest = new LLMRequest();
                llmRequest.setMessages(messages);
                LLMResponse llmResponse = provider.chat(llmRequest);
                String content = llmResponse.getContent();
                lastRawContent = content;

                Map<String, Object> parsed = parseJsonToMap(content);
                if (parsed != null) {
                    lastParsed = parsed;
                }
                thoughtProcess.add(new RoundThought(round, resolveAction(round, parsed), extractThought(parsed)));

                boolean needContinue = parsed != null && Boolean.TRUE.equals(parsed.get("needContinue"));
                if (!needContinue || round == MAX_ROUNDS) {
                    break;
                }
                // 追加本轮回复与继续指令，进入下一轮对话
                messages.add(new Message("assistant", content));
                messages.add(new Message("user",
                        "请基于上述分析继续深入验证。若已得出最终修复结论，请将 needContinue 设为 false 并给出最终的 errorAnalysis、fixedSql、fixSuggestion 等；若仍需进一步分析，请将 needContinue 设为 true。"));
            }
            return buildResponseFromParsed(lastParsed, thoughtProcess, lastRawContent);
        } catch (Exception e) {
            log.error("AI多轮分析SQL错误失败，返回最佳兜底结果", e);
            if (lastParsed != null || lastRawContent != null) {
                return buildResponseFromParsed(lastParsed, thoughtProcess, lastRawContent);
            }
            return buildFallbackResponse(thoughtProcess);
        }
    }
    // @AI-End Bb3Lm 20260721 Claude

    // @AI-Begin Cc7Nq 20260721 Claude
    /**
     * 构建第一轮 user prompt，包含错误信息、Schema与规则线索
     */
    private String buildFirstUserPrompt(String sql, String errorMessage, DatabaseType dbType,
                                        String schemaPrompt, String ruleHint) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("你是一个专业的数据库工程师，擅长分析和修复SQL错误。请分析以下SQL错误并提供修复方案。\n\n");
        prompt.append("数据库类型: ").append(dbType.getCode()).append("\n\n");
        prompt.append("出错的SQL语句:\n").append(sql).append("\n\n");
        prompt.append("错误信息:\n").append(errorMessage).append("\n\n");
        if (schemaPrompt != null && !schemaPrompt.isEmpty()) {
            prompt.append("数据库Schema信息:\n").append(schemaPrompt).append("\n\n");
        }
        if (ruleHint != null && !ruleHint.isEmpty()) {
            prompt.append(ruleHint).append("\n");
        }
        prompt.append("请通过多轮思考逐步深入分析。每轮返回如下JSON：\n");
        prompt.append("{\n");
        prompt.append("  \"thought\": \"本轮思考摘要\",\n");
        prompt.append("  \"action\": \"本轮动作标签（如初步分析/深入验证/最终结论）\",\n");
        prompt.append("  \"needContinue\": true或false（true表示需继续深入，false表示已得出最终结论）,\n");
        prompt.append("  \"errorAnalysis\": \"错误原因分析\",\n");
        prompt.append("  \"fixSuggestion\": \"修复建议\",\n");
        prompt.append("  \"fixedSql\": \"修复后的SQL语句（无法修复则为空字符串）\",\n");
        prompt.append("  \"fixSteps\": [\"步骤1\", \"步骤2\"],\n");
        prompt.append("  \"relatedObjects\": [\"相关表或列\"],\n");
        prompt.append("  \"preventionAdvice\": \"预防建议\"\n");
        prompt.append("}\n\n");
        prompt.append("请只返回JSON对象，不要包含其他文本。若当前轮已能给出最终修复结论，将 needContinue 设为 false；若还需进一步分析验证，设为 true。");
        return prompt.toString();
    }
    // @AI-End Cc7Nq 20260721 Claude

    // @AI-Begin Dd2Rp 20260721 Claude
    /**
     * 基于规则匹配构建线索文本（仅供参考注入prompt）
     */
    private String buildRuleHint(String sql, String errorMessage, DatabaseType dbType) {
        Map<String, String> rule = analyzeByRules(sql, errorMessage, dbType);
        if (rule == null) {
            return null;
        }
        StringBuilder hint = new StringBuilder();
        hint.append("系统初步规则匹配线索（仅供参考，请独立验证并完善）：\n");
        hint.append("- 初步分析：").append(rule.get("analysis")).append("\n");
        hint.append("- 初步建议：").append(rule.get("suggestion")).append("\n");
        return hint.toString();
    }
    // @AI-End Dd2Rp 20260721 Claude

    // @AI-Begin Ee5Sk 20260721 Claude
    /**
     * 安全获取Schema prompt，失败时返回null
     */
    private String safeGetSchemaPrompt(Long connectionId) {
        try {
            return schemaService.getSchemaPrompt(connectionId);
        } catch (Exception e) {
            log.debug("获取Schema信息失败，跳过: " + e.getMessage());
            return null;
        }
    }
    // @AI-End Ee5Sk 20260721 Claude

    // @AI-Begin Ff8Tl 20260721 Claude
    /**
     * 将大模型返回内容解析为Map，解析失败返回null
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> parseJsonToMap(String content) {
        if (content == null) {
            return null;
        }
        try {
            String json = content.trim();
            if (json.startsWith("```json")) {
                json = json.substring(7);
            } else if (json.startsWith("```")) {
                json = json.substring(3);
            }
            if (json.endsWith("```")) {
                json = json.substring(0, json.length() - 3);
            }
            json = json.trim();
            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            return mapper.readValue(json, Map.class);
        } catch (Exception e) {
            log.warn("解析AI响应JSON失败: " + e.getMessage());
            return null;
        }
    }
    // @AI-End Ff8Tl 20260721 Claude

    // @AI-Begin Gg4Um 20260721 Claude
    /**
     * 解析本轮动作标签，缺失时按轮次给默认值
     */
    private String resolveAction(int round, Map<String, Object> parsed) {
        if (parsed != null && parsed.get("action") instanceof String) {
            return (String) parsed.get("action");
        }
        if (round == 1) {
            return "初步分析";
        }
        if (round == MAX_ROUNDS) {
            return "最终结论";
        }
        return "深入验证";
    }
    // @AI-End Gg4Um 20260721 Claude

    // @AI-Begin Hh6Vn 20260721 Claude
    /**
     * 提取本轮思考摘要
     */
    private String extractThought(Map<String, Object> parsed) {
        if (parsed != null && parsed.get("thought") instanceof String) {
            return (String) parsed.get("thought");
        }
        return "";
    }
    // @AI-End Hh6Vn 20260721 Claude

    // @AI-Begin Jj1Wk 20260721 Claude
    /**
     * 由最后一轮解析结果构建响应，并填充思考链路与轮数
     */
    @SuppressWarnings("unchecked")
    private SQLErrorFixResponse buildResponseFromParsed(Map<String, Object> parsed,
                                                        List<RoundThought> thoughtProcess,
                                                        String rawContent) {
        SQLErrorFixResponse response = new SQLErrorFixResponse();
        response.setAnalysisRounds(thoughtProcess.size());
        response.setThoughtProcess(thoughtProcess);

        if (parsed == null) {
            response.setErrorAnalysis("AI分析结果解析失败，以下是AI原始回复：\n" + rawContent);
            response.setFixSuggestion("请根据上述分析手动修复SQL。");
            return response;
        }
        response.setErrorAnalysis((String) parsed.get("errorAnalysis"));
        response.setFixSuggestion((String) parsed.get("fixSuggestion"));
        response.setFixedSql((String) parsed.get("fixedSql"));
        response.setPreventionAdvice((String) parsed.get("preventionAdvice"));
        if (parsed.get("fixSteps") instanceof List) {
            List<String> steps = (List<String>) parsed.get("fixSteps");
            response.setFixSteps(steps);
        }
        if (parsed.get("relatedObjects") instanceof List) {
            List<String> objects = (List<String>) parsed.get("relatedObjects");
            response.setRelatedObjects(objects);
        }
        return response;
    }
    // @AI-End Jj1Wk 20260721 Claude

    // @AI-Begin Kk3Xm 20260721 Claude
    /**
     * 第一轮即失败时的通用兜底响应
     */
    private SQLErrorFixResponse buildFallbackResponse(List<RoundThought> thoughtProcess) {
        SQLErrorFixResponse response = new SQLErrorFixResponse();
        response.setAnalysisRounds(thoughtProcess.size());
        response.setThoughtProcess(thoughtProcess);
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
    // @AI-End Kk3Xm 20260721 Claude
}
